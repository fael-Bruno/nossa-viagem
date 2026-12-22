// Nossa Viagem - e-mails automaticos de lembrete (Supabase Edge Function)
// Roda via pg_cron todo dia as 12:05 UTC (09:05 America/Sao_Paulo).
// Le o estado em public.viagem_estado e envia pelo Gmail sac.rbs@gmail.com (SMTP + senha de app).
import nodemailer from "npm:nodemailer@6.9.14";

const TO = ["rafael-bs@hotmail.com.br", "juuhribeiro51@gmail.com"];
const APP_URL = "https://nossa-viagem-rafael-juliana.netlify.app/";

function money(v: number) {
  return v.toLocaleString("pt-BR", { style: "currency", currency: "BRL" });
}
function fmtDate(iso: string) {
  const [y, m, d] = iso.split("-");
  return `${d}/${m}/${y}`;
}
function shell(title: string, inner: string) {
  return `<!DOCTYPE html><html lang="pt-BR"><body style="margin:0;padding:0;background:#dff2fa;font-family:Arial,Helvetica,sans-serif">
  <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background:#dff2fa;padding:24px 12px"><tr><td align="center">
  <table role="presentation" width="600" cellpadding="0" cellspacing="0" style="max-width:600px;width:100%;background:#ffffff;border-radius:18px;overflow:hidden;box-shadow:0 10px 30px rgba(0,70,110,.22)">
    <tr><td bgcolor="#0288d1" style="background:linear-gradient(120deg,#01579b 0%,#0288d1 45%,#00acc1 80%,#ffb74d 130%);padding:26px 30px;color:#ffffff">
      <table role="presentation" width="100%" cellpadding="0" cellspacing="0"><tr>
        <td width="64"><div style="width:56px;height:56px;border-radius:50%;background:#ffffff;text-align:center;line-height:56px;font-size:30px">✈️</div></td>
        <td style="color:#ffffff">
          <div style="font-size:12px;letter-spacing:3px;font-weight:bold;opacity:.92">NOSSA VIAGEM</div>
          <div style="font-size:25px;font-weight:bold;margin-top:3px">${title}</div>
          <div style="font-size:13px;opacity:.92;margin-top:3px">🏖️ Balneário Camboriú · 03 a 10/08/2027 · Rafael, Juliana e Helena</div>
        </td>
        <td align="right" style="color:#ffffff;font-size:26px">🌴☀️</td>
      </tr></table>
    </td></tr>
    <tr><td style="padding:26px 30px;color:#234;font-size:15px;line-height:1.55">${inner}
      <p style="text-align:center;margin:28px 0 8px">
        <a href="${APP_URL}" style="background:#ff9800;color:#ffffff;text-decoration:none;padding:15px 36px;border-radius:30px;font-weight:bold;font-size:16px;display:inline-block;box-shadow:0 6px 16px rgba(255,152,0,.4)">✈️ Abrir o Nossa Viagem</a>
      </p>
      <p style="text-align:center;color:#789;font-size:12px;margin:8px 0 0">nossa-viagem-rafael-juliana.netlify.app</p>
    </td></tr>
    <tr><td bgcolor="#e1f5fe" style="background:#e1f5fe;padding:16px 30px;color:#546e7a;font-size:12px;line-height:1.5">
      🌊 E-mail automático do sistema Nossa Viagem. Depois de pagar, anexe o comprovante no app para confirmar e acompanhar a barrinha do avião até a praia.
    </td></tr>
  </table>
  </td></tr></table></body></html>`;
}
function amountBox(label: string, value: string, sub: string) {
  return `<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="margin:18px 0"><tr>
    <td bgcolor="#fff8e1" style="background:#fff8e1;border:2px dashed #ffb74d;border-radius:14px;padding:18px;text-align:center">
      <div style="color:#8d6e00;font-size:12px;letter-spacing:2px;font-weight:bold">${label}</div>
      <div style="color:#e65100;font-size:34px;font-weight:bold;margin:4px 0">${value}</div>
      <div style="color:#795548;font-size:13px">${sub}</div>
    </td></tr></table>`;
}
function barcode() {
  let bars = "";
  const widths = [3,1,2,1,4,1,1,3,2,2,1,4,1,2,3,1,1,2,4,1,3,1,2,1,1,4,2,1,3,2];
  for (const w of widths) bars += `<span style="display:inline-block;width:${w}px;height:44px;background:#263238;margin-right:2px"></span>`;
  return `<div style="text-align:center;margin:14px 0 4px">${bars}</div>`;
}

Deno.serve(async (req) => {
  let testMode = false;
  try { testMode = (await req.json())?.test === true; } catch { /* corpo vazio */ }
  const supaUrl = Deno.env.get("SUPABASE_URL")!;
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const gmailPass = Deno.env.get("GMAIL_APP_PASSWORD");
  if (!gmailPass) return new Response("missing GMAIL_APP_PASSWORD", { status: 500 });

  const res = await fetch(`${supaUrl}/rest/v1/viagem_estado?id=eq.1&select=data`, {
    headers: { apikey: serviceKey, Authorization: `Bearer ${serviceKey}` },
  });
  const rows = await res.json();
  const state = rows?.[0]?.data;
  if (!state) return new Response("no state", { status: 500 });

  // Hoje em America/Sao_Paulo
  const now = new Date(new Date().toLocaleString("en-US", { timeZone: "America/Sao_Paulo" }));
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const sent: string[] = [];
  const emails: { subject: string; html: string }[] = [];

  if (testMode) {
    const next = (state.items || []).find((i: any) => !i.paid && i.code);
    if (next) emails.push({
      subject: `🧾 Boleto da viagem vence em ${fmtDate(next.due)}`,
      html: shell("Boleto da viagem", `
        <p>Olá, Rafael e Juliana! 👋</p>
        <p>A <b>${next.label}</b> do pacote CVC vence em <b>${fmtDate(next.due)}</b>.</p>
        ${amountBox("🔒 VALOR PROTEGIDO", "R$ ••••", "Veja o valor no app, com seu login")}
        <p style="color:#678;font-size:13px;margin-bottom:4px">Linha digitável (copie para pagar no banco):</p>
        <p style="background:#f2f9fc;border:1px dashed #90caf9;border-radius:10px;padding:12px;font-family:monospace;font-size:14px;word-break:break-all">${next.code}</p>
        ${barcode()}`),
    });
    const savedT = (state.deposits || []).reduce((a: number, d: any) => a + (d.value || 0), 0);
    const goalT = state.goal || 5000;
    emails.push({
      subject: "🐷 Cofrinho da viagem — depósito do mês",
      html: shell("Cofrinho da viagem", `
        <p>Olá, Rafael e Juliana! 👋</p>
        <p>Chegou a hora do depósito mensal do cofrinho da viagem. 🚗💨 Rumo à praia!</p>
        ${amountBox("🔒 VALORES PROTEGIDOS", "R$ ••••", "Meta, guardado e sugestão do mês só no app, com seu login")}
        <p>O QR Code e o código Pix ficam no app, na aba <b>Cofrinho</b>. Depois de depositar, anexe o comprovante para confirmar.</p>`),
    });
  }

  // Boletos: avisar de 3 dias antes em diante, enquanto nao pago
  for (const it of testMode ? [] : state.items || []) {
    if (it.paid || !it.code) continue;
    const due = new Date(it.due + "T12:00:00");
    const diff = Math.round((due.getTime() - today.getTime()) / 86400000);
    if (diff > 3) continue;
    const when = diff > 1 ? `vence em ${diff} dias` : diff === 1 ? "vence amanhã" : diff === 0 ? "vence hoje" : "está vencido";
    emails.push({
      subject: `🧾 Boleto da viagem ${when} (${fmtDate(it.due)})`,
      html: shell("Boleto da viagem", `
        <p>Olá, Rafael e Juliana! 👋</p>
        <p>A <b>${it.label}</b> do pacote CVC <b>${when}</b> (${fmtDate(it.due)}).</p>
        ${amountBox("🔒 VALOR PROTEGIDO", "R$ ••••", "Veja o valor no app, com seu login")}
        <p style="color:#678;font-size:13px;margin-bottom:4px">Linha digitável (copie para pagar no banco):</p>
        <p style="background:#f2f9fc;border:1px dashed #90caf9;border-radius:10px;padding:12px;font-family:monospace;font-size:14px;word-break:break-all">${it.code}</p>
        ${barcode()}`),
    });
    break; // um boleto por dia
  }

  // Cofrinho: dia 2, avisar nos 3 dias antes e no dia, se nao depositou no ciclo
  const target = new Date(today.getFullYear(), today.getMonth(), 2);
  const altTarget = new Date(today.getFullYear(), today.getMonth() + 1, 2);
  for (const t of testMode ? [] : [target, altTarget]) {
    const diff = Math.round((t.getTime() - today.getTime()) / 86400000);
    if (diff < 0 || diff > 3) continue;
    const cycleStart = new Date(t); cycleStart.setMonth(cycleStart.getMonth() - 1); cycleStart.setDate(3);
    const deposited = (state.deposits || []).some((d: any) => {
      const dd = new Date(d.at + "T12:00:00");
      return dd >= cycleStart && dd <= t;
    });
    if (deposited) continue;
    const saved = (state.deposits || []).reduce((s: number, d: any) => s + (d.value || 0), 0);
    const goal = state.goal || 5000;
    const missing = Math.max(0, goal - saved);
    const monthsLeft = Math.max(1, (2027 - today.getFullYear()) * 12 + (7 - today.getMonth()));
    const monthly = Math.ceil(missing / monthsLeft);
    emails.push({
      subject: diff === 0 ? "🐷 Hoje é dia de depositar no cofrinho da viagem" : `🐷 Cofrinho da viagem: depósito em ${diff} ${diff === 1 ? "dia" : "dias"}`,
      html: shell("Cofrinho da viagem", `
        <p>Olá, Rafael e Juliana! 👋</p>
        <p>${diff === 0 ? "Hoje é dia 2, dia do depósito mensal do cofrinho." : `Faltam ${diff} ${diff === 1 ? "dia" : "dias"} para o depósito mensal do cofrinho (dia 2).`} 🚗💨 Rumo à praia!</p>
        ${amountBox("🔒 VALORES PROTEGIDOS", "R$ ••••", "Meta, guardado e sugestão do mês só no app, com seu login")}
        <p>O QR Code e o código Pix ficam no app, na aba <b>Cofrinho</b>. Depois de depositar, anexe o comprovante para confirmar.</p>`),
    });
    break;
  }

  if (!emails.length) return new Response(JSON.stringify({ sent: [] }), { headers: { "Content-Type": "application/json" } });

  const transporter = nodemailer.createTransport({
    host: "smtp.gmail.com", port: 465, secure: true,
    auth: { user: "sac.rbs@gmail.com", pass: gmailPass },
  });
  for (const e of emails) {
    await transporter.sendMail({
      from: "Nossa Viagem <sac.rbs@gmail.com>",
      to: TO.join(", "),
      subject: e.subject,
      text: "Abra este e-mail em um cliente com HTML ou acesse " + APP_URL,
      html: e.html,
    });
    sent.push(e.subject);
  }
  return new Response(JSON.stringify({ sent }), { headers: { "Content-Type": "application/json" } });
});
