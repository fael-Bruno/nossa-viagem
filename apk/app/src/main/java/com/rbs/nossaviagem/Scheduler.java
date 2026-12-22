package com.rbs.nossaviagem;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Scheduler {
    static final String PREFS = "viagem";
    static final int HOUR = 9;
    // Agendamento sempre fora da thread principal: cancelar/criar alarmes é
    // chamada de sistema e, repetido a cada sync da página, travava a UI (ANR).
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();

    public static void saveAndSchedule(Context ctx, String json) {
        final Context app = ctx.getApplicationContext();
        EXEC.execute(() -> {
            SharedPreferences sp = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            int hash = json == null ? 0 : json.hashCode();
            // Sync repetido sem mudança de estado não reagenda nada.
            if (hash == sp.getInt("stateHash", 0) && sp.getString("state", null) != null) return;
            sp.edit().putString("state", json).putInt("stateHash", hash).apply();
            scheduleNow(app);
        });
    }

    /** Força reagendar (abertura do app / boot), mesmo sem mudança de estado. */
    public static void schedule(Context ctx) {
        final Context app = ctx.getApplicationContext();
        EXEC.execute(() -> scheduleNow(app));
    }

    /** Versão síncrona para o BootReceiver usar com goAsync(). */
    public static void scheduleBlocking(Context ctx) { scheduleNow(ctx.getApplicationContext()); }

    private static void scheduleNow(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String json = sp.getString("state", null);
        // cancela agendamentos anteriores
        Set<String> old = sp.getStringSet("alarmIds", new HashSet<>());
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        for (String s : old) {
            try {
                int id = Integer.parseInt(s);
                am.cancel(pending(ctx, id, "", ""));
            } catch (Exception ignored) {}
        }
        Set<String> ids = new HashSet<>();
        if (json == null) { sp.edit().putStringSet("alarmIds", ids).apply(); return; }
        try {
            JSONObject st = new JSONObject(json);
            Calendar now = Calendar.getInstance();
            // ---- Boletos: todo dia a partir de 3 dias antes do vencimento, até pagar ----
            JSONArray items = st.optJSONArray("items");
            if (items != null) for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.getJSONObject(i);
                if (it.optBoolean("paid")) continue;
                Calendar due = parse(it.optString("due"));
                if (due == null) continue;
                Calendar start = (Calendar) due.clone(); start.add(Calendar.DAY_OF_YEAR, -3);
                // Só os próximos 14 dias de avisos; abertura/sync/boot reagenda,
                // então o aviso continua diário até pagar sem centenas de alarmes.
                Calendar end = Calendar.getInstance(); end.add(Calendar.DAY_OF_YEAR, 14);
                Calendar limit = (Calendar) due.clone(); limit.add(Calendar.DAY_OF_YEAR, 60);
                if (end.after(limit)) end = limit;
                Calendar day = (Calendar) start.clone();
                while (!day.after(end)) {
                    Calendar at = atHour(day);
                    if (at.after(now)) {
                        long diff = (due.getTimeInMillis() - day.getTimeInMillis()) / 86400000L;
                        String when = diff > 1 ? "vence em " + diff + " dias"
                            : diff == 1 ? "vence amanhã" : diff == 0 ? "vence hoje" : "está vencido";
                        String label = it.optString("label", "Boleto da viagem");
                        double v = it.optDouble("value", 0);
                        String body = label + " " + when + " (" + fmt(due) + ")" +
                            (v > 0 ? " · R$ " + String.format(Locale.forLanguageTag("pt-BR"), "%.2f", v) : "") +
                            ". Toque para abrir e pagar.";
                        int id = idFor("boleto-" + it.optString("id") + "-" + key(day));
                        alarm(ctx, am, id, at, "🧾 Boleto da viagem", body);
                        ids.add(String.valueOf(id));
                    }
                    day.add(Calendar.DAY_OF_YEAR, 1);
                }
            }
            // ---- Cofrinho: 3 dias antes do dia 2 até o dia 2, todo mês, até depositar no ciclo ----
            JSONArray deps = st.optJSONArray("deposits");
            Calendar base = Calendar.getInstance();
            for (int m = 0; m < 3; m++) {
                Calendar target = Calendar.getInstance();
                target.set(Calendar.DAY_OF_MONTH, 2);
                if (base.get(Calendar.DAY_OF_MONTH) > 2) target.add(Calendar.MONTH, 1);
                target.add(Calendar.MONTH, m);
                // ciclo: do dia 3 do mês anterior até o dia 2 do mês alvo
                Calendar cycleStart = (Calendar) target.clone();
                cycleStart.add(Calendar.MONTH, -1); cycleStart.set(Calendar.DAY_OF_MONTH, 3);
                boolean deposited = false;
                if (deps != null) for (int i = 0; i < deps.length(); i++) {
                    Calendar d = parse(deps.getJSONObject(i).optString("at"));
                    if (d != null && !d.before(cycleStart) && !d.after(target)) { deposited = true; break; }
                }
                if (deposited) continue;
                for (int off = 3; off >= 0; off--) {
                    Calendar day = (Calendar) target.clone(); day.add(Calendar.DAY_OF_YEAR, -off);
                    Calendar at = atHour(day);
                    if (at.after(now)) {
                        String body = off == 0
                            ? "Hoje é dia 2: dia de depositar no cofrinho da viagem 🐷 Toque para abrir e fazer o Pix."
                            : "Faltam " + off + (off == 1 ? " dia" : " dias") + " para o depósito do cofrinho (dia 2). Toque para abrir e fazer o Pix 🐷";
                        int id = idFor("cofre-" + key(target) + "-" + off);
                        alarm(ctx, am, id, at, "🐷 Cofrinho da viagem", body);
                        ids.add(String.valueOf(id));
                    }
                }
            }
        } catch (Exception ignored) {}
        sp.edit().putStringSet("alarmIds", ids).apply();
    }

    static void alarm(Context ctx, AlarmManager am, int id, Calendar at, String title, String body) {
        PendingIntent pi = pending(ctx, id, title, body);
        try {
            if (Build.VERSION.SDK_INT >= 31 && am.canScheduleExactAlarms())
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.getTimeInMillis(), pi);
            else
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.getTimeInMillis(), pi);
        } catch (Exception e) {
            try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.getTimeInMillis(), pi); } catch (Exception ignored) {}
        }
    }

    static PendingIntent pending(Context ctx, int id, String title, String body) {
        Intent i = new Intent(ctx, NotifyReceiver.class);
        i.putExtra("id", id); i.putExtra("title", title); i.putExtra("body", body);
        return PendingIntent.getBroadcast(ctx, id, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static Calendar atHour(Calendar day) {
        Calendar c = (Calendar) day.clone();
        c.set(Calendar.HOUR_OF_DAY, HOUR); c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c;
    }
    static Calendar parse(String s) {
        try {
            Calendar c = Calendar.getInstance();
            c.setTime(new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(s.substring(0, 10)));
            c.set(Calendar.HOUR_OF_DAY, 12);
            return c;
        } catch (Exception e) { return null; }
    }
    static String fmt(Calendar c) {
        return new SimpleDateFormat("dd/MM/yyyy", Locale.forLanguageTag("pt-BR")).format(c.getTime());
    }
    static String key(Calendar c) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.getTime());
    }
    static int idFor(String s) { return Math.abs(s.hashCode() % 100000000) + 1000; }
}
