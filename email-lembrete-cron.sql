-- Nossa Viagem: agendamento diario dos e-mails (09:05 America/Sao_Paulo = 12:05 UTC)
create extension if not exists pg_cron;
create extension if not exists pg_net;

-- A chave service_role fica guardada no Vault com o nome 'viagem_service_key'
-- (inserida uma unica vez pelo painel, sem aparecer neste arquivo).

select cron.unschedule('nossa-viagem-emails')
where exists (select 1 from cron.job where jobname = 'nossa-viagem-emails');

select cron.schedule(
  'nossa-viagem-emails',
  '5 12 * * *',
  $$
  select net.http_post(
    url := 'https://tfervsfscsgztlhrszcl.supabase.co/functions/v1/email-lembrete',
    headers := jsonb_build_object(
      'Content-Type', 'application/json',
      'Authorization', 'Bearer ' || (select decrypted_secret from vault.decrypted_secrets where name = 'viagem_service_key')
    ),
    body := '{}'::jsonb
  );
  $$
);
