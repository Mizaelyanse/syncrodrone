# Política de Privacidade — SYNCRONAG

Última atualização: 26/12/2026

## 1. Quem somos
O SYNCRONAG é um aplicativo de controle de manutenção para oficinas, desenvolvido e mantido pela **SYNCRONAG INOVA SIMPLES (I.S.)**.

- Responsável: SYNCRONAG INOVA SIMPLES (I.S.) — CNPJ 70.891.530/0001-52
- Endereço: Rua São Judas Tadeu, 3764 — Jardim Santa Rita — Pirassununga/SP — CEP 13631-223
- E-mail: syncronag@outlook.com
- WhatsApp e telefone: (19) 99517-1628 (+55 19 99517-1628)
- Instagram: @blvckbloc (instagram.com/blvckbloc)

## 2. Papéis de cada um
- A **oficina** (empresa que contrata o SYNCRONAG) decide quais dados registra sobre os próprios clientes e equipamentos. Para esses dados, a oficina é a **controladora** e a SYNCRONAG é a **operadora**, que guarda e processa os dados em nome da oficina.
- Para os dados das **contas de acesso** (administradores e técnicos), a SYNCRONAG é a controladora.

## 3. Dados que o app usa
**Contas de acesso:**
- nome completo, usuário de login, empresa e unidade de trabalho;
- senha, guardada **apenas como código embaralhado (hash)**: ninguém, nem a SYNCRONAG, consegue ver a senha;
- registro de tentativas de login erradas, para proteger a conta.

**Ordens de serviço (registradas pela oficina):**
- nome e telefone/WhatsApp do cliente da oficina;
- modelo e frota / número de série do equipamento, problema, peças, serviço executado e tempos de mão de obra;
- fotos do equipamento tiradas pela oficina (somente com o plugin Fotos na OS);
- com o plugin Clientes e frota: cadastro do cliente da oficina (nome ou razão social, CPF/CNPJ, telefone, e-mail, endereço e observações, todos opcionais exceto o nome) e os equipamentos dele (modelo, frota/número de série e ano);
- assinatura feita na tela por quem retira o equipamento, e a assinatura eletrônica do técnico (feita com a senha dele);
- nome e CPF de quem retira o equipamento e, quando não é o proprietário, o nome do proprietário em nome de quem retira (para comprovar a retirada);
- histórico de andamento, edições e versões anteriores (auditoria).

**Plugin Estoque e Financeiro (quando a oficina contrata):**
- peças em estoque, custos, preços, orçamentos, aprovações e pagamentos recebidos (valor, forma e data). O app **não acessa contas bancárias** nem dados de cartão.

**Outros:**
- logo da empresa, enviada pela SYNCRONAG ou pela oficina;
- notificações para o administrador sobre as ordens de serviço;
- pedido de avaliação na Play Store, feito pela própria Google Play.

O app **não usa localização**, **não tem anúncios** e **não vende dados**.

## 4. Para que usamos
Somente para o funcionamento do serviço: registrar e acompanhar manutenções, gerar documentos (PDF), avisar o administrador, calcular orçamentos e cobranças da oficina e manter o histórico para auditoria. Base legal: execução do contrato com a oficina, cumprimento de obrigações legais e exercício regular de direitos (LGPD, art. 7º).

## 5. Onde os dados ficam e quem tem acesso
- Os dados ficam em servidores do **Supabase** localizados no **Brasil (São Paulo)**, com conexão criptografada e acesso restrito: cada empresa só enxerga os próprios dados, e dentro da empresa cada pessoa só faz o que o seu perfil permite. O celular guarda uma cópia **criptografada**, apagada ao sair da conta.
- Fotos e PDFs só saem do aparelho quando a própria oficina decide compartilhar (por exemplo, enviar o PDF ao cliente pelo WhatsApp). No PDF, o CPF aparece mascarado.
- **Acompanhamento do cliente (plugin):** quando a oficina envia o link de uma OS, quem tiver esse link vê apenas o nome da oficina, o equipamento, a frota/número de série, a unidade e as etapas com datas. O link não mostra telefone, CPF, valores nem observações internas, e expira 30 dias após a entrega.
- Não compartilhamos dados com terceiros, exceto os provedores necessários para o serviço funcionar (Supabase, GitHub Pages para as páginas públicas e Google Play) ou por ordem legal.

## 6. Por quanto tempo guardamos
- **Contas de acesso:** enquanto a conta existir. 30 dias após o pedido de exclusão, tudo é apagado de vez (veja o item 8).
- **Ordens de serviço:** enquanto o contrato da oficina estiver ativo e, depois, pelo prazo necessário para cumprir obrigações legais e para defesa em eventuais processos. Por segurança e auditoria, **ordens de serviço assinadas não são apagadas pelo app**; o nome de quem assinou permanece no registro do serviço prestado. Exceção: quando o administrador pede a exclusão da empresa (item 8).

## 7. Seus direitos (LGPD)
Você pode pedir confirmação, acesso, correção, anonimização, portabilidade ou exclusão dos seus dados, e informações sobre compartilhamento, pelo contato acima.
- **Clientes das oficinas:** como a oficina é a controladora, os pedidos devem ser feitos à oficina; a SYNCRONAG ajuda a oficina a atendê-los.

## 8. Exclusão de conta
Qualquer pessoa com conta no app pode pedir a exclusão:
1. **No app:** Configurações → **Solicitar exclusão da minha conta**, informando um e-mail ou telefone para retorno; ou
2. **Fora do app:** pelo e-mail syncronag@outlook.com ou pelo WhatsApp (19) 99517-1628, com o nome da empresa, seu nome e o usuário de login.

**30 dias** depois do pedido, os dados são apagados de vez, sem cópia:
- **Pedido do administrador:** a empresa inteira (ordens de serviço, fotos, clientes e frota, estoque, financeiro, avisos, auditoria, técnicos e logins).
- **Pedido de outra pessoa:** login, senha e dados de contato. As ordens de serviço continuam com a oficina, que é a dona desses registros.

Até o prazo, o pedido pode ser cancelado pelo mesmo contato.

## 9. Segurança
Senhas embaralhadas (hash com sal), limite de tentativas de senha com bloqueio, permissões por perfil, empresas separadas, histórico de edições sem exclusão e comunicação criptografada com os servidores.

## 10. Mudanças
Se esta política mudar, a nova versão será publicada neste endereço e no app, com a data atualizada.
