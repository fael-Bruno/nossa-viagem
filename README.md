# Nossa Viagem

Sistema web + app Android para controlar, em casal, os boletos e o cofrinho de uma viagem em família — com comprovante conferido antes de qualquer valor contar como pago ou depositado.

**Site:** https://nossa-viagem-rafael-juliana.netlify.app/ *(acesso restrito aos dois usuários)*

## O que faz

- **Boletos:** parcelas com vencimento, status de pagamento e comprovante anexado (ver e baixar)
- **Cofrinho:** meta de economia, depósitos via Pix (QR Code + copiar código) e histórico por mês
- **Comprovantes dentro do app:** visualização com zoom de pinça, arrastar e rolagem, sem abrir aba nova; PDF renderizado como imagem
- **Login separado para cada um**, mesmos dados, com registro de quem pagou/depositou
- **Olhinho de privacidade:** oculta os valores na tela, lembrando a escolha no aparelho
- **Central de avisos (sininho):** abas Principal e Histórico, com contadores
- **E-mails automáticos de lembrete** (boleto e cofrinho), com valores mascarados
- **App Android:** desbloqueio por digital ou PIN ao abrir, notificações locais de vencimento e atualização obrigatória com download direto da nova versão

## Tecnologias

- **Front-end:** HTML, CSS e JavaScript (página única, sem framework)
- **Back-end:** Supabase (PostgreSQL com Row Level Security + Storage privado para os comprovantes, download por URL assinada)
- **E-mails:** Supabase Edge Function + `pg_cron`, envio via SMTP
- **App Android:** Java nativo (WebView + biometria/PIN, alarmes locais de notificação)
- **Hospedagem:** Netlify (site) e Google Drive (APK)

## Segurança

- Documentos e comprovantes só aparecem após o login
- Regras de acesso no banco limitam os dados aos dois usuários autorizados
- Segredos (senhas, chave de assinatura do app) ficam fora do repositório — ver `.gitignore`
