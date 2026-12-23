"use strict";
const URL_ = "https://yjfevmsyyynwodtalkfg.supabase.co";
const CHAVE = "sb_publishable_ugVCtLSr64FPNosUqrPIcQ_hrxFAxW0"; // pública: o servidor só devolve o andamento desta OS
const NOMES = { Recebido:"Recebido", AguardandoAutorizacao:"Aguardando aprovação do orçamento", EmDiagnostico:"Em diagnóstico",
  AguardandoPeca:"Aguardando peça", Aguardando:"Aguardando", EmManutencao:"Em manutenção", Pronto:"Pronto para retirada", Entregue:"Entregue" };
const GRUPO = { Recebido:"aguardando", AguardandoAutorizacao:"aguardando", AguardandoPeca:"aguardando", Aguardando:"aguardando",
  EmDiagnostico:"trabalho", EmManutencao:"trabalho", Pronto:"saida", Entregue:"entregue" };
const FRASE = { aguardando:"Seu equipamento está na fila ou aguardando algo para continuar.", trabalho:"Nossa equipe está trabalhando no seu equipamento.",
  saida:"Tudo pronto! Pode vir buscar seu equipamento.", entregue:"Equipamento entregue. Obrigado pela confiança!" };
const esc = (t) => String(t ?? "").replace(/[&<>"']/g, (c) => ({ "&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;" }[c]));
const quando = (ms) => ms ? new Date(Number(ms)).toLocaleString("pt-BR", { dateStyle:"short", timeStyle:"short" }) : "";
const dia = (ms) => ms ? new Date(Number(ms)).toLocaleDateString("pt-BR", { timeZone:"UTC" }) : "";
const c = document.getElementById("conteudo");
function falha(msg) {
  document.getElementById("empresa").textContent = "Acompanhamento";
  c.innerHTML = `<div class="cartao" style="text-align:center"><p>${esc(msg)}</p><p class="muted">Se precisar, fale com a oficina pelo WhatsApp.</p></div>`;
}
(async () => {
  const t = new URLSearchParams(location.search).get("t") || "";
  if (t.length < 32) return falha("Link de acompanhamento inválido.");
  let d;
  try {
    const r = await fetch(URL_ + "/rest/v1/rpc/acompanhar", { method:"POST", headers:{ apikey:CHAVE, Authorization:"Bearer " + CHAVE, "Content-Type":"application/json" }, body:JSON.stringify({ t }) });
    d = r.ok ? await r.json() : null;
  } catch { return falha("Sem conexão. Tente de novo em instantes."); }
  if (!d) return falha("Este link não está disponível.");
  if (d.expirado) { document.getElementById("empresa").textContent = d.empresa; return falha("Este serviço já foi encerrado e o link expirou."); }
  document.getElementById("empresa").textContent = d.empresa;
  document.getElementById("os").textContent = "Ordem de serviço nº " + String(d.numero).padStart(4, "0");
  const g = GRUPO[d.status] || "aguardando";
  const ordem = ["aguardando", "trabalho", "saida", "entregue"], i = ordem.indexOf(g);
  c.innerHTML = `
    <div class="status g-${g}"><span>Situação atual</span><b>${esc(NOMES[d.status] || d.status)}</b><span>${FRASE[g]}</span></div>
    <div class="cartao">
      <div class="passos">${["Recebido", "Em trabalho", "Pronto", "Entregue"].map((r, k) => `<div class="passo ${k <= i ? "feito" : ""}"><i></i>${r}</div>`).join("")}</div>
    </div>
    <div class="cartao"><div class="kv">
      <div>Equipamento</div><div><b>${esc(d.equipamento)}</b></div>
      ${d.serie ? `<div>Frota / SN</div><div>${esc(d.serie)}</div>` : ""}
      <div>Unidade</div><div>${esc(d.unidade)}</div>
      <div>Entrada</div><div>${dia(d.entrada)}</div>
      ${d.entregue_em ? `<div>Entregue em</div><div>${quando(d.entregue_em)}</div>` : ""}
    </div></div>
    <div class="cartao"><b>Etapas</b>${(d.etapas || []).slice().reverse().map((e) => `<div class="etapa"><div class="ponto"></div><div><b>${esc(NOMES[e.status] || e.status)}</b><div class="muted">${quando(e.em)}</div></div></div>`).join("")}</div>`;
})();
