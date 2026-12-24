"use strict";
// ======================= Servidor (o mesmo do app) =======================
const URL_ = "https://yjfevmsyyynwodtalkfg.supabase.co";
const CHAVE = "sb_publishable_ugVCtLSr64FPNosUqrPIcQ_hrxFAxW0"; // pública: a segurança vem das regras do banco
const FUNCAO = "/functions/v1/admin-usuarios";

// Sessão só nesta aba do navegador (fecha a aba = sai)
const sessao = {
  get() { try { return JSON.parse(sessionStorage.getItem("syncronag") || "null"); } catch { return null; } },
  set(v) { v ? sessionStorage.setItem("syncronag", JSON.stringify(v)) : sessionStorage.removeItem("syncronag"); },
};

async function http(metodo, caminho, corpo, extras = {}, autenticado = true) {
  const s = sessao.get();
  if (autenticado && s && Date.now() > s.expira - 60000) await renovar();
  const tok = autenticado ? sessao.get()?.acesso : null;
  let r;
  try {
    r = await fetch(URL_ + caminho, {
      method: metodo,
      headers: { apikey: CHAVE, Authorization: "Bearer " + (tok || CHAVE), "Content-Type": "application/json", ...extras },
      body: corpo === undefined ? undefined : JSON.stringify(corpo),
    });
  } catch { throw new Error("Sem conexão com o servidor. Verifique a internet."); }
  const t = await r.text();
  const j = t ? (() => { try { return JSON.parse(t); } catch { return t; } })() : null;
  if (!r.ok || (j && j.erro)) {
    const m = (j && (j.erro || j.message || j.msg)) || "";
    if (r.status === 401) { sessao.set(null); throw new Error("Sessão encerrada. Entre de novo."); }
    throw Object.assign(new Error(m && !/row-level|permission denied/.test(m) ? m : "O servidor recusou a operação (sem permissão)."), { precisaCodigo: !!(j && j.precisa_codigo) });
  }
  return j;
}
async function renovar() {
  const s = sessao.get(); if (!s) return;
  const r = await fetch(URL_ + "/auth/v1/token?grant_type=refresh_token", {
    method: "POST", headers: { apikey: CHAVE, "Content-Type": "application/json" }, body: JSON.stringify({ refresh_token: s.renovacao }),
  });
  if (!r.ok) { sessao.set(null); throw new Error("Sessão encerrada. Entre de novo."); }
  const n = await r.json();
  sessao.set({ ...s, acesso: n.access_token, renovacao: n.refresh_token, expira: Date.now() + (n.expires_in || 3600) * 1000 });
}
const ler = (t, q = "") => http("GET", `/rest/v1/${t}?select=*${q ? "&" + q : ""}`);
const criar = (t, linha) => http("POST", `/rest/v1/${t}`, linha, { Prefer: "return=minimal" });
const mudar = (t, filtro, valores) => http("PATCH", `/rest/v1/${t}?${filtro}`, valores, { Prefer: "return=minimal" });
const funcao = (acao, corpo = {}) => http("POST", FUNCAO, { acao, ...corpo });
const auditar = (empresa, acao, os = 0) => criar("auditoria", { empresa, acao, os });

// ======================= Ajudas =======================
const $ = (s) => document.querySelector(s);
const esc = (t) => String(t ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const normalizar = (t) => (t ?? "").trim().toLowerCase().normalize("NFD").replace(/\p{Mn}+/gu, "").replace(/[^a-z0-9._-]/g, "");
const dataHora = (ms) => ms ? new Date(Number(ms)).toLocaleString("pt-BR", { dateStyle: "short", timeStyle: "short" }) : "—";
const data = (ms) => ms ? new Date(Number(ms)).toLocaleDateString("pt-BR", { timeZone: "UTC" }) : "—";
const os4 = (n) => String(Math.trunc(Number(n)) || 0).padStart(4, "0"); // sempre número (nunca HTML)
const q = encodeURIComponent; // valores dentro dos filtros da API
// Plural certo: pl(1, "técnico", "técnicos") -> "1 técnico"
const pl = (n, um, varios) => `${n} ${n === 1 ? um : varios}`;
// OS e clientes: o número/id vêm da coluna do banco (nunca do documento editável)
const osDe = (l) => ({ ...l.dados, numero: Number(l.numero) });
const clienteDe = (l) => ({ ...l.dados, id: String(l.id) });
// Data de entrada = o dia de hoje (meia-noite UTC), igual ao app; evita "amanhã" depois das 21h
const hojeUtc = () => { const d = new Date(); return Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()); };
const PERMISSOES = [
  ["tecnicos", "Técnicos e unidades"], ["estoque", "Estoque (cadastrar peças, preços)"], ["financeiro", "Financeiro (orçamentos, cobrança, valor da hora)"],
  ["graficos", "Gráficos"], ["auditoria", "Auditoria"], ["regras", "Regras da oficina"], ["planilhas", "Relatórios (PDF e Excel)"], ["plugins", "Pedir plugins"],
];
const PLUGINS = [["estoque", "Estoque e Financeiro"], ["acompanhamento", "Acompanhamento do cliente"], ["clientes", "Clientes e frota"], ["fotos", "Fotos na OS"]];
const STATUS = {
  Recebido: ["Recebido", "aguardando"], AguardandoAutorizacao: ["Aguardando autorização", "aguardando"], AguardandoPeca: ["Aguardando peça", "aguardando"],
  Aguardando: ["Aguardando", "aguardando"], EmDiagnostico: ["Em diagnóstico", "trabalho"], EmManutencao: ["Em manutenção", "trabalho"],
  Pronto: ["Pronto", "saida"], Entregue: ["Entregue", "entregue"],
};
const selo = (st) => { const [r, g] = STATUS[st] || [st, "aguardando"]; return `<span class="selo s-${g}">${esc(r)}</span>`; };
function cnpjValido(c) {
  const d = (c || "").replace(/\D/g, "").split("").map(Number);
  if (d.length !== 14 || d.every((x) => x === d[0])) return false;
  const dv = (n) => { const p = n === 12 ? [5,4,3,2,9,8,7,6,5,4,3,2] : [6,5,4,3,2,9,8,7,6,5,4,3,2]; const r = p.reduce((s, x, i) => s + x * d[i], 0) % 11; return r < 2 ? 0 : 11 - r; };
  return dv(12) === d[12] && dv(13) === d[13];
}
const fmtCnpj = (c) => { const n = (c || "").replace(/\D/g, ""); return n.length === 14 ? `${n.slice(0,2)}.${n.slice(2,5)}.${n.slice(5,8)}/${n.slice(8,12)}-${n.slice(12)}` : c; };
const pasta = (cor) => `<svg viewBox="0 0 84 68"><path d="M0 12h32l7 8H0z" fill="${cor}" opacity=".75"/><rect y="18" width="84" height="50" rx="5" fill="${cor}"/></svg>`;

// ======================= Estado e telas =======================
const estado = { tela: "", eu: null, empresa: null, msg: null, cache: {} };
function aviso(texto, tipo = "ok") { estado.msg = { texto, tipo }; }
function msgHtml() { const m = estado.msg; estado.msg = null; return m ? `<div class="msg ${m.tipo}">${esc(m.texto)}</div>` : ""; }
function abrirModal(html) { const d = document.createElement("div"); d.className = "fundo-modal"; d.innerHTML = `<div class="modal">${html}</div>`; d.onclick = (e) => { if (e.target === d) d.remove(); }; document.body.append(d); return d; }
async function acao(fn, ok) {
  try { await fn(); if (ok) aviso(ok); } catch (e) { aviso(e.message, "erro"); }
  desenhar();
}

function telaLogin(erro = "") {
  $("#app").innerHTML = `
  <div class="login">
    <div style="text-align:center;margin-bottom:18px"><img src="../logo.png" width="72" style="border-radius:16px"><h1 style="margin-top:10px">SYNCRONAG</h1><p class="sub">Painel para computador</p></div>
    <div class="cartao">
      ${erro ? `<div class="msg erro">${esc(erro)}</div>` : ""}
      <label class="campo">Empresa<input id="emp" autocomplete="organization"></label>
      <label class="campo">Usuário<input id="usu" autocomplete="username"></label>
      <label class="campo">Senha<input id="sen" type="password" autocomplete="current-password"></label>
      <button class="btn" id="entrar" style="width:100%">Entrar</button>
      <p class="muted" style="text-align:center;margin-top:14px">O acesso é fornecido pela SYNCRONAG. <a href="../">Política de privacidade</a></p>
    </div>
  </div>`;
  const ir = async () => {
    $("#entrar").disabled = true; $("#entrar").textContent = "Entrando…";
    try {
      const dados = { empresa: $("#emp").value, login: $("#usu").value, senha: $("#sen").value };
      try { await entrar(dados); } catch (e) { if (!e.precisaCodigo) throw e; telaCodigo(dados); }
    } catch (e) { telaLogin(e.message); }
  };
  $("#entrar").onclick = ir; $("#sen").onkeydown = (e) => { if (e.key === "Enter") ir(); };
}

async function entrar(dados) {
  const r = await http("POST", FUNCAO, { acao: "entrar", ...dados }, {}, false);
  sessao.set({ acesso: r.sessao.access_token, renovacao: r.sessao.refresh_token, expira: Date.now() + (r.sessao.expires_in || 3600) * 1000, perfil: r.perfil, empresa: r.empresa });
  iniciar();
}

/** Suporte com o código ativado: senha certa, falta o código do celular (ou um código reserva). */
function telaCodigo(dados, erro = "", reserva = false) {
  $("#app").innerHTML = `
  <div class="login">
    <div style="text-align:center;margin-bottom:18px"><img src="../logo.png" width="72" style="border-radius:16px"><h1 style="margin-top:10px">Código do celular</h1><p class="sub">${reserva ? "Digite um dos códigos reserva que você guardou." : "Está no seu aplicativo autenticador."}</p></div>
    <div class="cartao">
      ${erro ? `<div class="msg erro">${esc(erro)}</div>` : ""}
      <label class="campo">${reserva ? "Código reserva" : "Código de 6 números"}<input id="cod" ${reserva ? 'autocomplete="off" maxlength="12"' : 'inputmode="numeric" autocomplete="one-time-code" maxlength="7"'}></label>
      ${reserva ? `<p class="muted">Vale uma vez e desliga o código no celular, para você ativar de novo.</p>` : ""}
      <button class="btn" id="entrar" style="width:100%">Entrar</button>
      <p class="muted" style="text-align:center;margin-top:14px"><a href="#" id="trocarModo">${reserva ? "Usar o código do celular" : "Estou sem o celular"}</a> · <a href="#" id="voltar">Voltar</a></p>
    </div>
  </div>`;
  const ir = async () => {
    const codigo = $("#cod").value.trim();
    if (!codigo) return;
    $("#entrar").disabled = true; $("#entrar").textContent = "Conferindo…";
    try { await entrar({ ...dados, codigo }); } catch (e) { e.precisaCodigo ? telaCodigo(dados, e.message, reserva) : telaLogin(e.message); }
  };
  $("#cod").focus();
  $("#entrar").onclick = ir; $("#cod").onkeydown = (e) => { if (e.key === "Enter") ir(); };
  $("#trocarModo").onclick = (e) => { e.preventDefault(); telaCodigo(dados, "", !reserva); };
  $("#voltar").onclick = (e) => { e.preventDefault(); telaLogin(); };
}

async function sair() {
  try { const s = sessao.get(); if (s) await auditar(s.perfil.empresa, "Saiu do painel web"); } catch {}
  sessao.set(null); location.hash = ""; telaLogin();
}

function iniciar() {
  const s = sessao.get();
  if (!s) return telaLogin();
  estado.eu = s.perfil; estado.empresa = s.empresa;
  if (!location.hash) location.hash = estado.eu.papel === "SUPORTE" ? "#notificacoes" : "#andamento";
  desenhar();
}
window.onhashchange = () => desenhar();

const pode = (p) => estado.eu.papel === "SUPORTE" || (estado.eu.papel === "ADM" && estado.eu.permissoes && estado.eu.permissoes[p]);
function menu() {
  const eu = estado.eu, h = location.hash;
  const itens = eu.papel === "SUPORTE"
    ? [["#notificacoes", "Notificações"], ["#clientes", "Clientes"], ["#nova", "Nova empresa"], ["#conta", "Minha conta"]]
    : [["#registrar", "Registrar OS"], ["#andamento", "OS em andamento"], ["#registros", "Histórico"],
       ...(eu.papel === "ADM" ? [["#avisos", "Avisos"]] : []), ...(pode("graficos") ? [["#graficos", "Gráficos"]] : []),
       ...(pode("planilhas") ? [["#relatorios", "Relatórios"]] : []),
       ...(eu.papel === "ADM" ? [["#meusplugins", "Plugins"]] : []), ...(pode("tecnicos") ? [["#tecnicos", "Técnicos"]] : []),
       ...(pode("auditoria") ? [["#auditoria", "Auditoria"]] : []), ...(eu.papel === "ADM" ? [["#config", "Configurações"]] : [])];
  return itens.map(([k, r]) => `<a href="${k}" class="${h.startsWith(k) ? "ativo" : ""}">${r}${k === "#notificacoes" || k === "#avisos" ? ' <span id="contador" class="contador"></span>' : ""}</a>`).join("");
}

async function desenhar() {
  if (!sessao.get()) return telaLogin();
  const eu = estado.eu;
  const quem = eu.papel === "SUPORTE" ? `Suporte / ${esc(eu.nome)}` : `${esc(estado.empresa.nome)} / ${esc(eu.nome)}`;
  $("#app").innerHTML = `
  <header><button class="menu-btn" id="menuBtn">☰ Menu</button><img src="../logo.png" alt=""><span class="marca">SYNCRONAG</span><span class="quem">${quem}</span><button id="sair">Sair</button></header>
  <div class="tudo"><nav>${menu()}</nav><main id="conteudo"><p class="muted">Carregando…</p></main></div>`;
  $("#sair").onclick = sair;
  // Celular: o menu abre por cima e fecha ao escolher
  $("#menuBtn").onclick = () => $("nav").classList.toggle("aberto");
  $("nav").onclick = (e) => { if (e.target.closest("a")) $("nav").classList.remove("aberto"); };
  if (eu.papel === "SUPORTE") contarNotificacoes();
  // Itens de plugin: só aparecem com o plugin ligado (e a caixinha liberada, no caso de Estoque e Financeiro)
  if (eu.papel !== "SUPORTE") pluginsAtivos().then((a) => {
    const extras = [...(a.has("clientes") ? [["#meusclientes", "Clientes e frota"]] : []),
      ...(a.has("estoque") && pode("estoque") ? [["#estoque", "Estoque"]] : []), ...(a.has("estoque") && pode("financeiro") ? [["#financeiro", "Financeiro"]] : [])]
      .filter(([k]) => !document.querySelector(`nav a[href="${k}"]`));
    const reg = [...document.querySelectorAll("nav a")].find((x) => x.getAttribute("href") === "#registros");
    reg?.insertAdjacentHTML("afterend", extras.map(([k, r]) => `<a href="${k}" class="${location.hash.startsWith(k) ? "ativo" : ""}">${r}</a>`).join("")); }).catch(() => {});
  if (eu.papel === "ADM") ler("avisos", "lido=eq.false").then((l) => { const el = $("#contador"); if (el) el.textContent = l.length || ""; }).catch(() => {});
  const [rota, arg] = location.hash.slice(1).split("/");
  // #plugins e #pedidos: endereços antigos, hoje dentro de Notificações
  const telas = { notificacoes, plugins: notificacoes, pedidos: notificacoes, clientes, cliente, nova, andamento, registrar, avisos, graficos, meusplugins: meusPlugins, meusclientes: meusClientes, conta, config, regras: regrasTela, registros, os: verOs, tecnicos, auditoria: auditoriaEmpresa, estoque: estoqueTela, financeiro: financeiroTela, relatorios };
  try { await (telas[rota] || (() => {}))(arg ? decodeURIComponent(arg) : undefined); }
  catch (e) { $("#conteudo").innerHTML = msgHtml() + `<div class="msg erro">${esc(e.message)}</div>`; }
}

// ======================= Minha conta (suporte) =======================
async function conta() {
  const { celulares } = await funcao("celular_lista");
  $("#conteudo").innerHTML = msgHtml() + `<h1>Minha conta</h1><p class="sub">${esc(estado.eu.nome)}, usuário ${esc(estado.eu.login)}</p>
    <div class="cartao"><b>Trocar minha senha</b><div class="dois" style="margin-top:10px"><label class="campo">Senha atual<input id="atual" type="password" autocomplete="current-password"></label><label class="campo">Nova senha (mín. 8)<input id="nova" type="password" autocomplete="new-password"></label></div>
      <button class="btn" id="trocar">Trocar senha</button></div>
    <div class="cartao ${celulares.length ? "" : "atencao"}"><b>Código no celular</b><p class="muted">Além da senha, a entrada pede um código que muda a cada 30 segundos. ${celulares.length ? "Qualquer um destes celulares gera o código." : "Hoje a conta entra só com a senha."}</p>
      ${celulares.map((c) => `<div class="linha"><span style="flex:1"><b>${esc(c.nome)}</b><br><span class="muted">Desde ${esc(new Date(c.desde).toLocaleDateString("pt-BR"))}</span></span><button class="btn perigo" data-tirar="${esc(c.id)}" data-nome="${esc(c.nome)}">Remover</button></div>`).join("")}
      <div style="margin-top:12px"><button class="btn" id="novoCel">${celulares.length ? "Adicionar outro celular" : "Ativar"}</button>${celulares.length ? `<button class="btn linha2" id="novosCod">Gerar novos códigos reserva</button>` : ""}</div></div>`;
  $("#trocar").onclick = () => acao(() => funcao("trocar_minha_senha", { atual: $("#atual").value, nova: $("#nova").value }), "Senha trocada.");
  $("#novoCel").onclick = novoCelular;
  if ($("#novosCod")) $("#novosCod").onclick = async () => { try { mostrarCodigos((await funcao("celular_codigos")).codigos); } catch (e) { aviso(e.message, "erro"); desenhar(); } };
  document.querySelectorAll("[data-tirar]").forEach((b) => b.onclick = () => {
    const m = abrirModal(`<h2>Remover ${esc(b.dataset.nome)}?</h2><p class="muted">${celulares.length === 1 ? "É o único celular. A conta volta a entrar só com a senha." : "Os outros celulares continuam valendo."}</p><button class="btn perigo" id="ok">Remover</button><button class="btn linha2" id="nao">Cancelar</button>`);
    m.querySelector("#nao").onclick = () => m.remove();
    m.querySelector("#ok").onclick = () => { m.remove(); acao(() => funcao("celular_remover", { id: b.dataset.tirar }), "Celular removido."); };
  });
}

function mostrarCodigos(codigos) {
  const m = abrirModal(`<h2>Guarde os códigos reserva</h2><p class="muted">Se você perder o celular, um deles libera a entrada. Guarde fora do celular. Eles não aparecem de novo.</p>
    <pre style="columns:2;font-size:17px;background:#F4F6FA;padding:14px;border-radius:10px;user-select:all">${codigos.map(esc).join("\n")}</pre><button class="btn linha2" id="copiar">Copiar</button><button class="btn" id="ok">Já guardei</button>`);
  m.onclick = null; // clicar fora não pode perder os códigos
  m.querySelector("#copiar").onclick = (e) => navigator.clipboard.writeText(codigos.join("\n")).then(() => { e.target.textContent = "Copiado"; }, () => {});
  m.querySelector("#ok").onclick = () => { m.remove(); desenhar(); };
}

function novoCelular() {
  const m = abrirModal(`<h2>Código no celular</h2><div id="corpo"><label class="campo">Nome deste celular<input id="nomeCel" maxlength="40" value="${esc(("Celular de " + estado.eu.nome).slice(0, 40))}"></label><button class="btn" id="seguir">Continuar</button><button class="btn linha2" id="nao">Cancelar</button></div><div id="erroCel"></div>`);
  m.onclick = null;
  const falhou = (e) => { m.querySelector("#erroCel").innerHTML = `<div class="msg erro" style="margin:12px 0 0">${esc(e.message)}</div>`; };
  const cancelar = () => { m.querySelector("#nao").onclick = () => m.remove(); };
  cancelar();
  m.querySelector("#seguir").onclick = async (ev) => {
    ev.target.disabled = true; m.querySelector("#erroCel").innerHTML = "";
    let c;
    try { c = await funcao("celular_iniciar", { nome: m.querySelector("#nomeCel").value }); } catch (e) { ev.target.disabled = false; return falhou(e); }
    const qr = qrcode(0, "M"); qr.addData(c.uri); qr.make();
    m.querySelector("#corpo").innerHTML = `<p>1. Abra seu aplicativo autenticador, como o Duo Mobile ou o Google Authenticator, toque em + e leia este QR.</p>
      <div style="width:210px">${qr.createSvgTag({ scalable: true, margin: 8 })}</div>
      <details><summary class="muted">Não consigo ler o QR</summary><p class="muted">Escolha "inserir chave" no autenticador e digite:</p><code style="user-select:all;overflow-wrap:anywhere">${esc(c.segredo)}</code></details>
      <p style="margin-top:10px">2. Digite o código que apareceu.</p><label class="campo">Código de 6 números<input id="codCel" inputmode="numeric" autocomplete="one-time-code" maxlength="7"></label>
      <button class="btn" id="ativar">Ativar</button><button class="btn linha2" id="nao">Cancelar</button>`;
    cancelar(); m.querySelector("#codCel").focus();
    m.querySelector("#ativar").onclick = async (e2) => {
      e2.target.disabled = true; m.querySelector("#erroCel").innerHTML = "";
      try {
        const r = await funcao("celular_confirmar", { id: c.id, codigo: m.querySelector("#codCel").value });
        // as outras sessões caem; esta continua, já com o código conferido
        sessao.set({ ...sessao.get(), acesso: r.sessao.access_token, renovacao: r.sessao.refresh_token, expira: Date.now() + (r.sessao.expires_in || 3600) * 1000 });
        m.remove();
        if (r.codigos) mostrarCodigos(r.codigos); else { aviso("Celular adicionado."); desenhar(); }
      } catch (e) { e2.target.disabled = false; falhou(e); }
    };
  };
}

// ======================= SUPORTE =======================
async function clientes() {
  const lista = (await ler("empresas", "order=nome")).filter((e) => e.codigo !== "syncronag")
    .sort((a, b) => (a.excluida - b.excluida));
  const c = $("#conteudo");
  c.innerHTML = msgHtml() + `<h1>Clientes</h1><p class="sub">${pl(lista.filter((e) => !e.excluida).length, "ativo", "ativos")}. Busque por nome ou CNPJ.</p>
    <div class="cartao" style="display:flex;gap:12px;align-items:center"><input id="busca" placeholder="Buscar por nome ou CNPJ" style="flex:1;padding:10px 12px;border:1.5px solid #C7CCD6;border-radius:10px"><a class="btn" href="#nova" style="text-decoration:none">+ Nova empresa</a></div>
    <div class="grade" id="pastas"></div>`;
  const pintar = () => {
    const b = normalizar($("#busca").value), n = $("#busca").value.replace(/\D/g, "");
    const f = lista.filter((e) => (!b && !n) || (b && normalizar(e.nome).includes(b)) || (n.length >= 3 && (e.cnpj || "").replace(/\D/g, "").includes(n)));
    $("#pastas").innerHTML = f.map((e) => {
      const cor = e.excluida ? "#9AA1AE" : !e.ativa ? "#F47230" : "#1877F2";
      const st = e.excluida ? "Excluída" : !e.ativa ? "Bloqueada" : (e.cnpj || "sem CNPJ");
      return `<div class="pasta" data-c="${esc(e.codigo)}">${pasta(cor)}<b>${esc(e.nome)}</b><span>${esc(st)}</span></div>`;
    }).join("") || `<p class="muted">Nada encontrado.</p>`;
    document.querySelectorAll(".pasta").forEach((p) => p.onclick = () => location.hash = "#cliente/" + encodeURIComponent(p.dataset.c));
  };
  $("#busca").oninput = pintar; pintar();
}

async function cliente(codigo) {
  const [e] = await ler("empresas", "codigo=eq." + q(codigo));
  if (!e) throw new Error("Cliente não encontrado.");
  const aba = estado.cache.aba || "dados";
  const c = $("#conteudo");
  const st = e.excluida ? "Excluída" : !e.ativa ? "Bloqueada" : "Ativa";
  c.innerHTML = msgHtml() + `<p class="muted"><a href="#clientes">‹ Clientes</a></p><h1>${esc(e.nome)}</h1>
    <p class="sub">${st} · ${esc(e.cnpj || "sem CNPJ")}</p>
    <div class="abas">${[["dados","Dados"],["usuarios","Usuários"],["plugins","Plugins"],["auditoria","Auditoria"]].map(([k,r]) => `<button class="aba ${aba===k?"ativa":""}" data-a="${k}">${r}</button>`).join("")}</div>
    <div id="aba"></div>`;
  document.querySelectorAll(".aba").forEach((b) => b.onclick = () => { estado.cache.aba = b.dataset.a; desenhar(); });
  const alvo = $("#aba");
  if (aba === "dados") {
    const campos = [["nome","Nome da empresa"],["cnpj","CNPJ"],["responsavel","Responsável (ADM principal)"],["cargo","Cargo / setor"],["telefone","Telefone / WhatsApp"],["email","E-mail"],["observacoes","Observações (só a SYNCRONAG vê)"]];
    alvo.innerHTML = `<div class="cartao"><div class="dois">${campos.map(([k,r]) => `<label class="campo">${r}<input data-k="${k}" value="${esc(e[k])}"></label>`).join("")}</div>
      <button class="btn" id="salvar">Salvar dados</button></div>
      <div class="cartao"><b>Ações</b><p class="muted">Tudo fica registrado na auditoria do cliente.</p>
      <button class="btn linha2" id="notificar">Enviar aviso ao cliente</button>
      ${e.excluida ? "" : `<button class="btn linha2" id="bloquear">${e.ativa ? "Bloquear acesso" : "Liberar acesso"}</button><button class="btn perigo" id="excluir">Excluir cliente</button>`}</div>`;
    $("#salvar").onclick = () => acao(async () => {
      const v = Object.fromEntries([...alvo.querySelectorAll("[data-k]")].map((i) => [i.dataset.k, i.value.trim()]));
      if (v.nome.length < 3) throw new Error("O nome da empresa precisa ter pelo menos 3 letras.");
      if (v.cnpj && !cnpjValido(v.cnpj)) throw new Error("CNPJ inválido.");
      v.cnpj = v.cnpj ? fmtCnpj(v.cnpj) : "";
      await mudar("empresas", "codigo=eq." + q(e.codigo), v); await auditar(e.codigo, "Suporte atualizou os dados da empresa");
    }, "Dados salvos.");
    $("#notificar").onclick = () => {
      const m = abrirModal(`<h2>Aviso para ${esc(e.nome)}</h2><p class="muted">Aparece nos avisos (e notificação) do administrador.</p>
        <label class="campo">Título<input id="t"></label><label class="campo">Mensagem<textarea id="x" rows="4"></textarea></label>
        <button class="btn" id="env">Enviar</button>`);
      m.querySelector("#env").onclick = () => { const t = m.querySelector("#t").value.trim(), x = m.querySelector("#x").value.trim(); m.remove();
        acao(async () => { if (!t || !x) throw new Error("Escreva o título e a mensagem.");
          await criar("avisos", { id: crypto.randomUUID(), empresa: e.codigo, numero: 0, titulo: "SYNCRONAG: " + t, texto: x, em: Date.now(), notificado: false, lido: false, categoria: "syncronag" });
          await auditar(e.codigo, `Suporte enviou o aviso "${t}"`); }, "Aviso enviado."); };
    };
    if (!e.excluida) {
      $("#bloquear").onclick = () => acao(async () => { await mudar("empresas", "codigo=eq." + q(e.codigo), { ativa: !e.ativa });
        await auditar(e.codigo, e.ativa ? "Suporte bloqueou o acesso da empresa" : "Suporte liberou o acesso da empresa"); }, e.ativa ? "Empresa bloqueada." : "Empresa liberada.");
      $("#excluir").onclick = () => { if (confirm(`Excluir ${e.nome}? Ninguém da empresa entra mais. Os dados continuam guardados.`))
        acao(async () => { await mudar("empresas", "codigo=eq." + q(e.codigo), { ativa: false, excluida: true });
          await auditar(e.codigo, "Suporte encerrou o contrato da empresa (acesso excluído; dados guardados)"); }, "Cliente excluído."); };
    }
  }
  if (aba === "usuarios") {
    const [pessoas, unidades] = await Promise.all([ler("perfis", "empresa=eq." + q(e.codigo) + "&excluido=eq.false&order=papel,nome"), ler("unidades", "empresa=eq." + q(e.codigo) + "&order=nome")]);
    alvo.innerHTML = `<div class="cartao"><table><tr><th>Nome</th><th>Perfil</th><th>Usuário</th><th>Situação</th><th></th></tr>
      ${pessoas.map((u) => `<tr><td><b>${esc(u.nome)}</b>${u.papel === "ADM" ? `<div class="muted">Pode: ${esc(PERMISSOES.filter(([k]) => u.permissoes?.[k]).map(([,r]) => r.split(" (")[0]).join(", ") || "nada liberado")}</div>` : `<div class="muted">${esc(unidades.find((x) => x.id === u.unidade)?.nome || "")}</div>`}</td>
        <td>${u.papel === "ADM" ? "Administrador" : "Técnico"}</td><td>${esc(u.login)}</td>
        <td>${!u.ativo ? '<span class="selo s-entregue">Bloqueado</span>' : u.travado ? '<span class="selo s-aguardando">Travado</span>' : "Ativo"}</td>
        <td style="white-space:nowrap">${u.papel === "ADM" ? `<button class="btn linha2" data-perm="${esc(u.id)}">Permissões</button>` : ""}<button class="btn linha2" data-senha="${esc(u.id)}">Nova senha</button><button class="btn ${u.ativo ? "perigo" : "linha2"}" data-bloq="${esc(u.id)}">${u.ativo ? "Bloquear" : "Liberar"}</button></td></tr>`).join("")}
      </table><p><button class="btn" id="novoUsu">+ Adicionar usuário</button></p></div>`;
    alvo.querySelectorAll("[data-perm]").forEach((b) => b.onclick = () => {
      const u = pessoas.find((x) => x.id === b.dataset.perm);
      const m = abrirModal(`<h2>O que ${esc(u.nome.split(" ")[0])} pode fazer</h2><div class="caixas">${PERMISSOES.map(([k, r]) => `<label><input type="checkbox" value="${k}" ${u.permissoes?.[k] ? "checked" : ""}> ${r}</label>`).join("")}</div><p><button class="btn" id="ok">Salvar</button></p>`);
      m.querySelector("#ok").onclick = () => { const p = Object.fromEntries(PERMISSOES.map(([k]) => [k, m.querySelector(`[value=${k}]`).checked])); m.remove();
        acao(async () => { await mudar("perfis", "id=eq." + q(u.id), { permissoes: p });
          await auditar(e.codigo, `Suporte alterou as permissões de ${u.nome}: ` + (PERMISSOES.filter(([k]) => p[k]).map(([, r]) => r.split(" (")[0]).join(", ") || "nenhuma")); }, "Permissões salvas."); };
    });
    alvo.querySelectorAll("[data-senha]").forEach((b) => b.onclick = () => {
      const u = pessoas.find((x) => x.id === b.dataset.senha);
      const m = abrirModal(`<h2>Nova senha de ${esc(u.nome)}</h2><p class="muted">Também destrava o acesso.</p><label class="campo">Senha nova (mín. 8)<input id="s" type="password"></label><button class="btn" id="ok">Salvar</button>`);
      m.querySelector("#ok").onclick = () => { const s = m.querySelector("#s").value; m.remove(); acao(() => funcao("nova_senha", { usuario: u.id, senha: s }), `Senha de ${u.nome} trocada.`); };
    });
    alvo.querySelectorAll("[data-bloq]").forEach((b) => b.onclick = () => {
      const u = pessoas.find((x) => x.id === b.dataset.bloq);
      acao(async () => { await mudar("perfis", "id=eq." + q(u.id), { ativo: !u.ativo, falhas: 0, espera_ate: 0, travado: false });
        await auditar(e.codigo, (u.ativo ? "Suporte bloqueou " : "Suporte liberou ") + u.nome); }, u.ativo ? `${u.nome} bloqueado.` : `${u.nome} liberado.`);
    });
    $("#novoUsu").onclick = () => {
      const m = abrirModal(`<h2>Novo usuário em ${esc(e.nome)}</h2>
        <label class="campo">Perfil<select id="papel"><option value="TECNICO">Técnico</option><option value="ADM">Administrador</option></select></label>
        <label class="campo">Nome completo<input id="nome"></label><label class="campo">Usuário (login)<input id="login"></label>
        <label class="campo">Senha inicial (mín. 8)<input id="senha" type="password"></label>
        <label class="campo" id="uniBox">Unidade<select id="uni">${unidades.map((u) => `<option value="${esc(u.id)}">${esc(u.nome)}</option>`).join("")}</select></label>
        <div id="permBox" class="caixas" style="display:none">${PERMISSOES.map(([k, r]) => `<label><input type="checkbox" value="${k}" checked> ${r}</label>`).join("")}</div>
        <p><button class="btn" id="ok">Cadastrar</button></p>`);
      const papel = m.querySelector("#papel");
      papel.onchange = () => { const adm = papel.value === "ADM"; m.querySelector("#uniBox").style.display = adm ? "none" : ""; m.querySelector("#permBox").style.display = adm ? "" : "none"; };
      m.querySelector("#ok").onclick = () => {
        const v = { empresa: e.codigo, papel: papel.value, nome: m.querySelector("#nome").value, login: m.querySelector("#login").value, senha: m.querySelector("#senha").value,
          unidade: m.querySelector("#uni").value, permissoes: Object.fromEntries(PERMISSOES.map(([k]) => [k, m.querySelector(`[value=${k}]`).checked])) };
        m.remove(); acao(() => funcao("criar_usuario", v), `${v.nome.trim()} cadastrado. Usuário: ${normalizar(v.login)}`);
      };
    };
  }
  if (aba === "plugins") {
    const st = await ler("plugins", "empresa=eq." + q(e.codigo));
    alvo.innerHTML = `<div class="cartao">${PLUGINS.map(([id, nome]) => { const a = st.find((x) => x.plugin === id)?.status === "Ativo";
      return `<div class="linha"><div class="cresce"><b>${nome}</b><div class="muted">${a ? "Liberado" : "Desligado"}</div></div><button class="btn ${a ? "perigo" : ""}" data-p="${id}" data-a="${a}">${a ? "Desligar" : "Liberar"}</button></div>`; }).join("")}</div>`;
    alvo.querySelectorAll("[data-p]").forEach((b) => b.onclick = () => {
      const id = b.dataset.p, liga = b.dataset.a !== "true", nome = PLUGINS.find(([x]) => x === id)[1], existe = st.some((x) => x.plugin === id);
      acao(async () => {
        const status = liga ? "Ativo" : "Disponivel";
        existe ? await mudar("plugins", `empresa=eq.${q(e.codigo)}&plugin=eq.${q(id)}`, { status }) : await criar("plugins", { empresa: e.codigo, plugin: id, status });
        await criar("avisos", { id: crypto.randomUUID(), empresa: e.codigo, numero: 0, titulo: (liga ? "Plugin liberado: " : "Plugin desligado: ") + nome,
          texto: liga ? "A SYNCRONAG liberou o plugin. O menu já está disponível." : "Fale com a SYNCRONAG para saber mais.", em: Date.now(), notificado: false, lido: false, categoria: "syncronag" });
        await auditar(e.codigo, (liga ? "Suporte liberou o plugin " : "Suporte desligou o plugin ") + nome);
      }, liga ? "Plugin liberado." : "Plugin desligado.");
    });
  }
  if (aba === "auditoria") await listaAuditoria(alvo, e.codigo);
}

async function listaAuditoria(alvo, empresa) {
  const regs = await ler("auditoria", `empresa=eq.${q(empresa)}&order=em.desc&limit=2000`);
  const suporte = estado.eu.papel === "SUPORTE";
  alvo.innerHTML = (suporte ? `<div class="cartao"><b>Exportar auditoria com selo SYNCRONAG</b>
      <p class="muted">PDF para enviar ao cliente, com código de conferência e impressão digital (SHA-256). O cliente confere a autenticidade na página pública de verificação.</p>
      <div style="display:flex;gap:12px;flex-wrap:wrap;align-items:end"><label class="campo" style="margin:0">De (opcional)<input id="selDe" type="date"></label>
        <label class="campo" style="margin:0">Até<input id="selAte" type="date" value="${isoDe(Date.now() - new Date().getTimezoneOffset() * 6e4)}"></label>
        <button class="btn" id="selar">Exportar auditoria com selo (PDF)</button></div><div id="erroSelo" class="msg erro" style="display:none;margin-top:10px"></div></div>` : "") + `<div class="cartao"><p class="muted">Registro de tudo o que foi feito na empresa, inclusive pelo suporte. Ninguém altera nem apaga.</p>
    <input id="bAud" placeholder="Buscar (pessoa, ação, nº da OS, data)" style="width:100%;padding:10px 12px;border:1.5px solid #C7CCD6;border-radius:10px">
    <p class="muted" id="nAud"></p><table><tr><th style="width:150px">Quando</th><th style="width:240px">Quem</th><th>O quê</th></tr><tbody id="tAud"></tbody></table></div>`;
  const pintar = () => {
    const ps = $("#bAud").value.split(/\s+/).map(normalizar).filter(Boolean);
    const f = regs.filter((r) => { const t = normalizar(r.por_nome) + " " + normalizar(r.acao) + " " + normalizar(r.papel) + " " + (r.os ? os4(r.os) : "") + " " + dataHora(r.em); return ps.every((p) => t.includes(p)); });
    $("#nAud").textContent = pl(f.length, "registro", "registros");
    $("#tAud").innerHTML = f.slice(0, 500).map((r) => `<tr><td>${dataHora(r.em)}</td><td>${esc(r.por_nome)}<div class="muted">${esc(r.papel)}</div></td><td>${r.os ? `OS nº ${os4(r.os)} · ` : ""}${esc(r.acao)}</td></tr>`).join("");
  };
  $("#bAud").oninput = pintar; pintar();
  if (suporte) $("#selar").onclick = async () => {
    const b = $("#selar"), erro = $("#erroSelo"); erro.style.display = "none";
    const deIso = $("#selDe").value, ateIso = $("#selAte").value;
    try {
      if (!ateIso) throw new Error("Escolha a data final.");
      const local = (iso, fim) => { const [a, m, d] = iso.split("-").map(Number); return new Date(a, m - 1, d, fim ? 23 : 0, fim ? 59 : 0, fim ? 59 : 0, fim ? 999 : 0).getTime(); };
      const de = deIso ? local(deIso, false) : 0, ate = local(ateIso, true);
      if (de > ate) throw new Error("A data inicial é depois da final.");
      b.disabled = true; b.textContent = "Selando…";
      const selo = await http("POST", "/rest/v1/rpc/selar_auditoria", { p_empresa: empresa, p_de: de, p_ate: ate });
      // Os mesmos registros que o servidor selou (em ordem), em páginas de 1000
      const todos = [];
      for (let ini = 0; ; ini += 1000) {
        const l = await ler("auditoria", `empresa=eq.${q(empresa)}&em=gte.${Number(selo.de)}&em=lte.${Number(selo.ate)}&order=em.asc,id.asc&limit=1000&offset=${ini}`);
        todos.push(...l); if (l.length < 1000) break;
      }
      if (todos.length !== Number(selo.qtd)) throw new Error("Os registros mudaram durante a exportação. Tente de novo.");
      const [emp] = await ler("empresas", "codigo=eq." + q(empresa));
      imprimirAuditoria(emp, todos, selo);
      aviso(`Selo ${selo.codigo} emitido (${pl(todos.length, "registro", "registros")}).`);
    } catch (e) { erro.style.display = "block"; erro.textContent = e.message; }
    finally { b.disabled = false; b.textContent = "Exportar auditoria com selo (PDF)"; }
  };
}

/** PDF da auditoria com o selo: código, SHA-256, declaração e como conferir. */
function imprimirAuditoria(emp, regs, selo) {
  const link = new URL("../verificar/?c=" + encodeURIComponent(selo.codigo), location.href).href;
  const periodo = `${Number(selo.de) > 0 ? dataHora(selo.de) : "desde o início"} a ${dataHora(selo.ate)}`;
  const carimbo = `<svg viewBox="0 0 120 120" width="104" height="104"><circle cx="60" cy="60" r="56" fill="none" stroke="#1B7F3B" stroke-width="3"/><circle cx="60" cy="60" r="47" fill="none" stroke="#1B7F3B" stroke-width="1.2"/>
    <path id="arcoS" d="M 18 60 A 42 42 0 0 1 102 60" fill="none"/><path id="arcoI" d="M 22 66 A 38 38 0 0 0 98 66" fill="none"/>
    <text font-size="10" font-weight="800" fill="#1B7F3B" letter-spacing="1.5"><textPath href="#arcoS" startOffset="50%" text-anchor="middle">SYNCRONAG</textPath></text>
    <text font-size="8" font-weight="700" fill="#1B7F3B" letter-spacing="1"><textPath href="#arcoI" startOffset="50%" text-anchor="middle">AUDITORIA ÍNTEGRA</textPath></text>
    <path d="M44 60 l11 11 l22 -24" fill="none" stroke="#1B7F3B" stroke-width="6" stroke-linecap="round" stroke-linejoin="round"/></svg>`;
  const div = document.createElement("div"); div.id = "impressao"; div.className = "m-auditoria";
  div.innerHTML = `<table class="rel-folha"><thead><tr><td><div class="rel-espaco"></div></td></tr></thead>
    <tfoot><tr><td><div class="aud-rodape">Selo ${esc(selo.codigo)} · confira em ${esc(link.replace(/\?.*$/, ""))} · SYNCRONAG / BLVCK BLOC Inova Simples · CNPJ 70.653.829/0001-79</div></td></tr></tfoot><tbody><tr><td>
    <div class="rel-cab"><img src="../logo.png" alt=""><div><h1>Relatório de auditoria</h1><div style="color:#555">Emitido pelo Suporte SYNCRONAG</div></div>
      <div class="dir">Emitido em ${dataHora(selo.gerado_em)}<br>por ${esc(estado.eu.nome)}</div></div>
    <div class="aud-selo">${carimbo}<div class="cresce"><div class="t">Selo de garantia SYNCRONAG</div>
      <div class="kv"><div>Código</div><div><b style="font-size:14pt;letter-spacing:1px">${esc(selo.codigo)}</b></div>
        <div>Empresa</div><div>${esc(emp?.nome || "")}${emp?.cnpj ? " · CNPJ " + esc(emp.cnpj) : ""}</div>
        <div>Período</div><div>${periodo}</div><div>Registros</div><div>${pl(regs.length, "registro", "registros")}</div>
        <div>SHA-256</div><div class="hash">${esc(selo.hash)}</div></div>
      <div class="conf">Confira a autenticidade em <b>${esc(link)}</b></div></div></div>
    <h2>Registros</h2>
    <table><tr><th style="width:5%">#</th><th style="width:17%">Data e hora</th><th style="width:22%">Quem</th><th>O que foi feito</th></tr>
      ${regs.map((r, i) => `<tr><td>${i + 1}</td><td>${dataHora(r.em)}</td><td>${esc(r.por_nome)}<div style="color:#666;font-size:8pt">${esc(r.papel)}</div></td><td>${r.os ? `OS nº ${os4(r.os)} · ` : ""}${esc(r.acao)}</td></tr>`).join("")}</table>
    <h2>Declaração de integridade</h2>
    <div class="aud-decl">
      <p>A SYNCRONAG declara que este relatório foi gerado diretamente do servidor, pelo Suporte SYNCRONAG, e reproduz na íntegra os ${pl(regs.length, "registro", "registros")} de auditoria da empresa no período indicado.</p>
      <p><b>Os registros de auditoria são invioláveis:</b> são gravados automaticamente pelo servidor, com data, hora e autor definidos pelo próprio servidor, e não podem ser alterados nem apagados por ninguém, pelo aplicativo, pelo painel ou por acesso direto ao banco de dados. A única remoção possível é a exclusão definitiva da conta, a pedido do próprio titular, conforme a LGPD.</p>
      <p><b>Como conferir:</b> no momento da emissão, o servidor calculou a impressão digital SHA-256 de todos os registros do período e a guardou com o código ${esc(selo.codigo)}. Na página de verificação, o servidor recalcula a impressão digital a partir dos registros atuais: se for idêntica, nenhum registro foi alterado, apagado ou incluído desde a emissão.</p>
      <p><b>Auditoria independente:</b> a SYNCRONAG mantém as portas abertas para auditorias externas. Mediante solicitação formal, disponibilizamos o acesso necessário para que um auditor independente confira os registros, a forma de gravação e o cálculo do selo. Contato: blvckbloc@outlook.com · WhatsApp (19) 99517-1628.</p>
    </div>
    <div class="aud-ass"><div><div class="l"></div>Suporte SYNCRONAG<br><span>${esc(estado.eu.nome)}</span></div><div><div class="l"></div>Recebido por (cliente)<br><span>Nome e data</span></div></div>
    </td></tr></tbody></table>`;
  document.getElementById("impressao")?.remove(); document.body.append(div);
  const tituloAntes = document.title; document.title = `Auditoria ${emp?.nome || ""} - selo ${selo.codigo}`.replace(/[\\/:*?"<>|]/g, "-");
  const fim = () => { div.remove(); document.title = tituloAntes; window.removeEventListener("afterprint", fim); };
  window.addEventListener("afterprint", fim);
  setTimeout(() => window.print(), 300);
}

async function nova() {
  const c = $("#conteudo");
  c.innerHTML = msgHtml() + `<h1>Nova empresa</h1><p class="sub">Cadastra o cliente, a primeira unidade e o login do ADM responsável.</p>
    <div class="cartao"><b>Empresa</b><div class="dois" style="margin-top:10px">
      <label class="campo">Nome da empresa<input id="nome"></label><label class="campo">CNPJ<input id="cnpj"></label>
      <label class="campo">Telefone / WhatsApp<input id="tel"></label><label class="campo">E-mail<input id="mail"></label>
      <label class="campo">Primeira unidade (ex.: cidade)<input id="uni"></label></div></div>
    <div class="cartao"><b>ADM responsável</b><div class="dois" style="margin-top:10px">
      <label class="campo">Nome completo<input id="resp"></label><label class="campo">Cargo / setor<input id="cargo"></label>
      <label class="campo">Usuário (login)<input id="login"></label><label class="campo">Senha inicial (mín. 8)<input id="senha" type="password"></label></div>
      <b>O que o ADM pode fazer</b><div class="caixas" style="margin-top:6px">${PERMISSOES.map(([k, r]) => `<label><input type="checkbox" value="${k}" checked> ${r}</label>`).join("")}</div></div>
    <button class="btn" id="criarEmp">Criar empresa</button>`;
  $("#criarEmp").onclick = () => {
    const v = (id) => $("#" + id).value.trim();
    const cnpj = v("cnpj");
    acao(async () => {
      if (cnpj && !cnpjValido(cnpj)) throw new Error("CNPJ inválido.");
      $("#criarEmp").disabled = true;
      await funcao("criar_empresa", { empresa_nome: v("nome"), unidade_nome: v("uni"), nome: v("resp"), login: v("login"), senha: $("#senha").value,
        cnpj: cnpj ? fmtCnpj(cnpj) : "", responsavel: v("resp"), cargo: v("cargo"), telefone: v("tel"), email: v("mail"),
        permissoes: Object.fromEntries(PERMISSOES.map(([k]) => [k, document.querySelector(`.caixas [value=${k}]`).checked])) });
      location.hash = "#clientes";
    }, `Empresa criada. Envie ao cliente: empresa "${v("nome")}", usuário "${normalizar(v("login"))}" e a senha inicial.`);
  };
}

// Tudo o que pede atenção do suporte, num lugar só
async function buscarNotificacoes() {
  const [ped, exc, travados, erros, selos] = await Promise.all([
    ler("pedidos_plugin", "order=em.desc"),
    ler("pedidos_exclusao", "concluido_em=eq.0&order=em.desc"),
    ler("perfis", "travado=eq.true&excluido=eq.false"),
    ler("perfis", "travado=eq.false&excluido=eq.false&falhas=gt.0"),
    ler("pedidos_selo", "status=eq.Pendente&order=em.asc").catch(() => []),
  ]);
  return { ped, pend: ped.filter((p) => p.status === "Pendente"), exc, travados, erros, selos };
}

async function contarNotificacoes() {
  try {
    const n = await buscarNotificacoes();
    const total = n.pend.length + n.exc.length + n.travados.length + n.selos.length;
    const el = $("#contador"); if (el) el.textContent = total ? String(total) : "";
  } catch (e) { /* o contador é só um extra */ }
}

const PAPEL = { ADM: "Administrador", TECNICO: "Técnico", SUPORTE: "Suporte" };

async function notificacoes() {
  const { ped, pend, exc, travados, erros, selos } = await buscarNotificacoes();
  const nomePlugin = (id) => PLUGINS.find(([x]) => x === id)?.[1] || id;
  const urgentes = pend.length + exc.length + travados.length + selos.length;
  const zap = (n) => "https://wa.me/" + (String(n).length <= 11 ? "55" : "") + String(n).replace(/\D/g, "");
  $("#conteudo").innerHTML = msgHtml() + `<h1>Notificações</h1>
    <p class="sub">${urgentes ? `${pl(urgentes, "item aguardando", "itens aguardando")} você.` : "Tudo em dia."} Alertas importantes dos clientes: plugins, auditorias, senhas e pedidos de exclusão.</p>
    <div class="cartao ${selos.length ? "atencao" : ""}"><b>Pedidos de auditoria com selo</b><p class="muted">Chame no WhatsApp, exporte a auditoria com selo na ficha do cliente e envie o PDF na conversa.</p>
      ${selos.map((p) => `<div class="linha"><div class="cresce"><b>${esc(p.empresa_nome)}</b> · pedido por ${esc(p.pedido_por)} em ${dataHora(p.em)}
        <div class="muted">WhatsApp ${esc(p.whatsapp)}${p.motivo ? " · " + esc(p.motivo) : ""}</div></div>
        <a class="btn" href="${esc(zap(p.whatsapp))}" target="_blank" rel="noopener" style="text-decoration:none">WhatsApp</a>
        <button class="btn linha2" data-selo-abrir="${esc(p.empresa)}">Abrir auditoria</button><button class="btn linha2" data-selo-ok="${esc(p.id)}">Marcar como enviado</button></div>`).join("") || '<p class="muted">Nenhum pedido aguardando.</p>'}</div>
    <div class="cartao ${pend.length ? "atencao" : ""}"><b>Pedidos de plugin</b>${pend.map((p) => `<div class="linha"><div class="cresce"><b>${esc(p.empresa_nome)} · ${esc(nomePlugin(p.plugin))}</b><div class="muted">Pedido por ${esc(p.pedido_por)} em ${dataHora(p.em)}</div></div>
      <button class="btn" data-ok="${esc(p.id)}">Liberar</button><button class="btn perigo" data-nao="${esc(p.id)}">Recusar</button></div>`).join("") || '<p class="muted">Nenhum pedido aguardando.</p>'}</div>
    <div class="cartao ${travados.length ? "atencao" : ""}"><b>Senhas travadas</b><p class="muted">Erraram a senha vezes demais e não conseguem entrar.</p>${travados.map((u) => `<div class="linha"><div class="cresce"><b>${esc(u.nome)}</b> · ${esc(PAPEL[u.papel] || u.papel)} · ${esc(u.empresa)}</div><button class="btn linha2" data-dest="${esc(u.id)}">Destravar</button></div>`).join("") || '<p class="muted">Ninguém travado.</p>'}</div>
    <div class="cartao ${exc.length ? "atencao" : ""}"><b>Pedidos de exclusão de conta</b>${exc.map((p) => `<div class="linha"><div class="cresce"><b>${esc(p.nome)} · ${esc(p.empresa_nome)}</b><div class="muted">Contato: ${esc(p.contato)}${p.motivo ? " · " + esc(p.motivo) : ""} · pedido em ${dataHora(p.em)}</div><div style="color:var(--erro)">Apagado de vez automaticamente em ${data(Number(p.em) + 30 * 864e5)}.</div></div><button class="btn linha2" data-canc="${esc(p.id)}">Cancelar pedido</button><button class="btn perigo" data-exc="${esc(p.id)}">Excluir agora</button></div>`).join("") || '<p class="muted">Nenhum pedido aguardando.</p>'}</div>
    <div class="cartao"><b>Senha errada recentemente</b><p class="muted">Ainda conseguem entrar; só para acompanhar.</p>${erros.map((u) => `<div class="linha"><div class="cresce">${esc(u.nome)} · ${esc(PAPEL[u.papel] || u.papel)} · ${esc(u.empresa)}<div class="muted">${pl(Number(u.falhas) || 0, "tentativa errada", "tentativas erradas")}</div></div></div>`).join("") || '<p class="muted">Nenhuma.</p>'}</div>
    <div class="cartao"><b>Plugins respondidos</b>${ped.filter((p) => p.status !== "Pendente").slice(0, 50).map((p) => `<div class="linha"><div class="cresce">${esc(p.empresa_nome)} · ${esc(nomePlugin(p.plugin))} · ${esc(p.status)}<div class="muted">por ${esc(p.respondido_por)} em ${dataHora(p.respondido_em)}</div></div></div>`).join("") || '<p class="muted">Nenhum.</p>'}
      <p class="muted">Para ligar um plugin sem pedido, abra o cliente → Plugins.</p></div>`;
  const responder = (id, aprovar) => { const p = ped.find((x) => x.id === id); const nome = nomePlugin(p.plugin);
    acao(async () => {
      await mudar("pedidos_plugin", "id=eq." + q(id), { status: aprovar ? "Ativo" : "Recusado", respondido_por: estado.eu.nome, respondido_em: Date.now() });
      const ja = await ler("plugins", `empresa=eq.${q(p.empresa)}&plugin=eq.${q(p.plugin)}`);
      const status = aprovar ? "Ativo" : "Recusado";
      ja.length ? await mudar("plugins", `empresa=eq.${q(p.empresa)}&plugin=eq.${q(p.plugin)}`, { status }) : await criar("plugins", { empresa: p.empresa, plugin: p.plugin, status });
      await criar("avisos", { id: crypto.randomUUID(), empresa: p.empresa, numero: 0, titulo: (aprovar ? "Plugin liberado: " : "Plugin não liberado: ") + nome,
        texto: aprovar ? "A SYNCRONAG liberou o plugin. O menu já está disponível." : "Fale com a SYNCRONAG para saber mais.", em: Date.now(), notificado: false, lido: false, categoria: "syncronag" });
      await auditar(p.empresa, (aprovar ? "Suporte liberou o plugin " : "Suporte recusou o plugin ") + nome);
    }, aprovar ? "Plugin liberado." : "Pedido recusado."); };
  document.querySelectorAll("[data-ok]").forEach((b) => b.onclick = () => responder(b.dataset.ok, true));
  document.querySelectorAll("[data-selo-abrir]").forEach((b) => b.onclick = () => { estado.cache.aba = "auditoria"; location.hash = "#cliente/" + encodeURIComponent(b.dataset.seloAbrir); });
  document.querySelectorAll("[data-selo-ok]").forEach((b) => b.onclick = () => { if (confirm("Confirma que o PDF com selo já foi enviado pelo WhatsApp? O cliente recebe um aviso."))
    acao(() => mudar("pedidos_selo", "id=eq." + q(b.dataset.seloOk), { status: "Enviado" }), "Pedido marcado como enviado."); });
  document.querySelectorAll("[data-nao]").forEach((b) => b.onclick = () => responder(b.dataset.nao, false));
  document.querySelectorAll("[data-exc]").forEach((b) => b.onclick = () => { if (confirm("Excluir agora, sem esperar os 30 dias? Pedido do administrador apaga a empresa inteira (OS, fotos, clientes, estoque, logins). Não dá para desfazer.")) acao(() => funcao("excluir_conta", { pedido: b.dataset.exc }), "Dados excluídos de vez."); });
  document.querySelectorAll("[data-canc]").forEach((b) => b.onclick = () => { if (confirm("Cancelar o pedido de exclusão? A conta continua como está.")) acao(() => funcao("excluir_conta", { pedido: b.dataset.canc, cancelar: true }), "Pedido cancelado."); });
  document.querySelectorAll("[data-dest]").forEach((b) => b.onclick = () => { const u = travados.find((x) => x.id === b.dataset.dest);
    acao(async () => { await mudar("perfis", "id=eq." + q(u.id), { falhas: 0, espera_ate: 0, travado: false }); await auditar(u.empresa, "Suporte destravou " + u.nome); }, "Destravado."); });
}

// ======================= ADM =======================
async function andamento() {
  const ordens = (await ler("ordens", "status=neq.Entregue&order=numero")).map(osDe);
  const grupos = [["aguardando", "Aguardando", "#F4B400"], ["trabalho", "Em trabalho", "#2E9E4F"], ["saida", "Aguardando saída", "#1877F2"]];
  $("#conteudo").innerHTML = msgHtml() + `<div style="display:flex;align-items:center"><h1 style="flex:1">OS em andamento</h1><a class="btn" href="#registrar" style="text-decoration:none">+ Registrar OS</a></div><p class="sub">${pl(ordens.length, "equipamento", "equipamentos")} na oficina.</p>
    <div class="grade" style="grid-template-columns:repeat(3,1fr)">${grupos.map(([g, r, cor]) => {
      const l = ordens.filter((o) => (STATUS[o.status] || [])[1] === g);
      return `<div class="cartao"><div style="display:flex;align-items:center;gap:12px">${pasta(cor).replace("<svg", '<svg style="width:56px;height:46px"')}<div><b style="font-size:18px">${r}</b><div class="muted">${l.length} OS</div></div></div>
        ${l.map((o) => `<div class="linha" style="cursor:pointer" data-os="${Number(o.numero)}"><div class="cresce"><b>OS nº ${os4(o.numero)} · ${esc(o.cliente)}</b><div class="muted">${esc(o.aeronave)} · ${esc(o.unidadeNome)} · entrada ${data(o.data)}</div></div>${selo(o.status)}</div>`).join("") || '<p class="muted">Nenhuma.</p>'}</div>`;
    }).join("")}</div>`;
  document.querySelectorAll("[data-os]").forEach((d) => d.onclick = () => location.hash = "#os/" + d.dataset.os);
}

async function registros() {
  const ordens = (await ler("ordens", "order=numero.desc")).map(osDe);
  $("#conteudo").innerHTML = msgHtml() + `<h1>Histórico</h1><p class="sub">Todas as OS. Entregues ficam só para consulta.</p>
    <div class="cartao"><input id="b" placeholder="Buscar cliente, equipamento, frota/SN ou nº" style="width:100%;padding:10px 12px;border:1.5px solid #C7CCD6;border-radius:10px">
    <table style="margin-top:10px"><tr><th>Nº</th><th>Entrada</th><th>Cliente</th><th>Equipamento</th><th>Frota / SN</th><th>Unidade</th><th>Status</th></tr><tbody id="t"></tbody></table></div>`;
  const pintar = () => {
    const b = normalizar($("#b").value);
    $("#t").innerHTML = ordens.filter((o) => !b || [o.cliente, o.aeronave, o.serie, os4(o.numero)].some((x) => normalizar(x).includes(b)))
      .slice(0, 500).map((o) => `<tr class="clicavel" data-os="${Number(o.numero)}"><td>${os4(o.numero)}</td><td>${data(o.data)}</td><td>${esc(o.cliente)}</td><td>${esc(o.aeronave)}</td><td>${esc(o.serie)}</td><td>${esc(o.unidadeNome)}</td><td>${selo(o.status)}</td></tr>`).join("");
    document.querySelectorAll("[data-os]").forEach((r) => r.onclick = () => location.hash = "#os/" + r.dataset.os);
  };
  $("#b").oninput = pintar; pintar();
}

// ======================= ADM: regras, fotos e utilidades (iguais às do app) =======================
const ehAdm = () => estado.eu.papel === "ADM";
const DIA = 86400000;
const CATEGORIA_PREVENTIVA = "Revisão preventiva";
const CATEGORIAS_PADRAO = {
  "Motor": ["Superaquecimento", "Rolamentos", "Vibração e fixação", "Cabos e conectores do motor", "Lubrificação"],
  "Elétrica": ["Cabos e conectores", "Fusíveis e relés", "Umidade ou oxidação", "Curto-circuito", "Tensão de alimentação"],
  "Bateria / alimentação": ["Ciclos e desgaste", "Carregador", "Conectores de carga", "Temperatura de uso"],
  "Eletrônica / placa": ["Umidade", "Firmware", "Conectores", "Alimentação da placa", "Dano por impacto"],
  "Hidráulica / pneumática": ["Mangueiras e conexões", "Vazamentos", "Filtros", "Pressão de trabalho", "Bomba"],
  "Mecânica / estrutura": ["Trincas", "Parafusos e fixação", "Alinhamento", "Desgaste de peças", "Causa de queda ou impacto"],
  "Sensores": ["Sujeira", "Calibração", "Fixação", "Firmware", "Cabo do sensor"],
  "Software / firmware": ["Versão do firmware", "Calibrações após atualizar", "Registros de erro", "Parâmetros"],
  "Outro": ["Histórico completo do equipamento"],
};
const CHECKLIST_PADRAO = ["Limpeza geral", "Fixações e parafusos", "Cabos e conectores", "Motores", "Baterias / alimentação", "Filtros",
  "Mangueiras e vedações", "Sensores", "Lubrificação", "Atualização de software"];
const CATALOGO = [
  ["estoque", "Estoque e Financeiro", "Peças por unidade com baixa automática pela OS, orçamento, cobrança e pagamentos.", true],
  ["acompanhamento", "Acompanhamento do cliente", "Link da OS por WhatsApp: o cliente acompanha as etapas sem senha.", true],
  ["clientes", "Clientes e frota", "Cadastro de clientes e equipamentos; a OS se preenche a partir dele.", true],
  ["fotos", "Fotos na OS", "Fotos do equipamento na entrada, guardadas na nuvem e no PDF.", true],
];
const GRUPO = { Recebido: 0, AguardandoAutorizacao: 0, AguardandoPeca: 0, Aguardando: 0, EmDiagnostico: 1, EmManutencao: 1, Pronto: 2, Entregue: 3 };

async function regrasDaOficina() {
  const [c] = await ler("config", "chave=eq.regras");
  const v = c?.valor || {};
  const ordem = v.ordem || Object.keys(v.categorias || {});
  return {
    prazoAtraso: v.prazoAtraso ?? 7, retornoDias: v.retornoDias ?? 30, existe: !!c,
    categorias: v.categorias ? Object.fromEntries(ordem.map((n) => [n, v.categorias[n] || []])) : CATEGORIAS_PADRAO,
    checklist: v.checklist || CHECKLIST_PADRAO,
  };
}
async function pluginsAtivos() { return new Set((await ler("plugins", "status=eq.Ativo")).map((p) => p.plugin)); }
const novoAviso = (numero, titulo, texto, categoria) => criar("avisos", { id: crypto.randomUUID(), empresa: estado.eu.empresa, numero, titulo, texto,
  em: Date.now(), notificado: false, lido: false, categoria });
const auditarAqui = (texto, os = 0) => auditar(estado.eu.empresa, texto, os);
// Assinatura: a senha do mecânico, conferida no servidor (igual ao app)
async function conferirSenha(usuario, senha) {
  if (!senha) throw new Error("Digite a senha para assinar.");
  await funcao("conferir_senha", { usuario, senha });
}
function pedirSenha(titulo, quem, depois) {
  const m = abrirModal(`<h2>${esc(titulo)}</h2><p class="muted">Assinatura de <b>${esc(quem.nome)}</b>: digite a senha dele(a).</p>
    <label class="campo">Senha<input id="s" type="password" autocomplete="off"></label><div id="e" class="msg erro" style="display:none"></div>
    <button class="btn" id="ok">Assinar</button><button class="btn linha2" id="no">Cancelar</button>`);
  const ok = async () => {
    m.querySelector("#ok").disabled = true;
    try { await conferirSenha(quem.id, m.querySelector("#s").value); m.remove(); await depois(); }
    catch (e) { const d = m.querySelector("#e"); d.style.display = "block"; d.textContent = e.message; m.querySelector("#ok").disabled = false; }
  };
  m.querySelector("#ok").onclick = ok; m.querySelector("#s").onkeydown = (e) => { if (e.key === "Enter") ok(); };
  m.querySelector("#no").onclick = () => m.remove(); m.querySelector("#s").focus();
}
function confirmar(titulo, texto, botao, depois) {
  const m = abrirModal(`<h2>${esc(titulo)}</h2><p>${texto}</p><button class="btn" id="ok">${esc(botao)}</button><button class="btn linha2" id="no">Cancelar</button>`);
  m.querySelector("#ok").onclick = () => { m.remove(); depois(); }; m.querySelector("#no").onclick = () => m.remove();
}
function pedirTexto(titulo, texto, rotulo, botao, obrigatorio, depois) {
  const m = abrirModal(`<h2>${esc(titulo)}</h2>${texto ? `<p class="muted">${texto}</p>` : ""}<label class="campo">${esc(rotulo)}<textarea id="t" rows="3"></textarea></label>
    <div id="e" class="msg erro" style="display:none"></div><button class="btn" id="ok">${esc(botao)}</button><button class="btn linha2" id="no">Cancelar</button>`);
  m.querySelector("#ok").onclick = () => { const v = m.querySelector("#t").value.trim();
    if (obrigatorio && !v) { const d = m.querySelector("#e"); d.style.display = "block"; d.textContent = "Preencha o campo."; return; }
    m.remove(); depois(v); };
  m.querySelector("#no").onclick = () => m.remove(); m.querySelector("#t").focus();
}

// Fotos: reduzidas como no app (lado máximo 1280, qualidade 70) e guardadas na pasta privada da empresa
async function reduzirFoto(arquivo) {
  const img = await createImageBitmap(arquivo);
  const k = Math.min(1, 1280 / Math.max(img.width, img.height));
  const c = document.createElement("canvas"); c.width = Math.round(img.width * k); c.height = Math.round(img.height * k);
  c.getContext("2d").drawImage(img, 0, 0, c.width, c.height);
  return await new Promise((r) => c.toBlob(r, "image/jpeg", 0.7));
}
async function arquivoNuvem(metodo, caminho, corpo, tipo) {
  if (Date.now() > sessao.get().expira - 60000) await renovar();
  const r = await fetch(`${URL_}/storage/v1/object/${caminho}`, { method: metodo, body: corpo,
    headers: { apikey: CHAVE, Authorization: "Bearer " + sessao.get().acesso, ...(tipo ? { "Content-Type": tipo } : {}) } });
  return r;
}
async function enviarFoto(blob) {
  const nome = crypto.randomUUID() + ".jpg";
  const r = await arquivoNuvem("POST", `fotos/${estado.eu.empresa}/${nome}`, blob, "image/jpeg");
  if (!r.ok && r.status !== 409) throw new Error("Não foi possível enviar a foto. Tente de novo.");
  return nome;
}
async function urlDaFoto(nome) {
  const r = await arquivoNuvem("GET", `authenticated/fotos/${estado.eu.empresa}/${nome}`);
  return r.ok ? URL.createObjectURL(await r.blob()) : null;
}

// Mesmas análises do app (Inteligencia.analisar): retorno, mesmo problema, mesma peça e padrão da frota
function analisar(serie, aeronave, categoria, pecas, todas, rg) {
  if (!serie.trim()) return [];
  const agora = Date.now(), al = [];
  const saida = (o) => o.entrega?.em || o.finalizacao?.assinadaEm || null;
  const mesma = todas.filter((o) => normalizar(o.serie) === normalizar(serie)).sort((a, b) => b.data - a.data);
  const ant = mesma.find((o) => saida(o));
  if (ant) { const dias = Math.floor((agora - saida(ant)) / DIA);
    if (dias >= 0 && dias <= rg.retornoDias) al.push(["Retorno", `este equipamento saiu há ${pl(dias, "dia", "dias")} (OS nº ${os4(ant.numero)}, ${ant.categoria || ant.tipo}). Possível garantia ou retrabalho.`, []]); }
  if (categoria && categoria !== CATEGORIA_PREVENTIVA) {
    const rep = mesma.filter((o) => o.categoria === categoria && agora - o.data <= 180 * DIA);
    if (rep.length) al.push(["Mesmo problema", `"${categoria}" já apareceu ${pl(rep.length, "vez", "vezes")} neste equipamento (OS nº ${rep.map((o) => os4(o.numero)).join(", ")}). Pode ser outra a causa.`,
      rg.categorias[categoria] || CATEGORIAS_PADRAO[categoria] || []]);
  }
  pecas.filter((p) => p.nome.trim()).forEach((p) => {
    const antes = mesma.filter((o) => agora - o.data <= 90 * DIA && [...(o.pecas || []), ...(o.finalizacao?.pecasExtras || [])].some((x) => normalizar(x.nome) === normalizar(p.nome)));
    if (antes.length) al.push(["Mesma peça", `"${p.nome}" já foi trocada neste equipamento nos últimos 90 dias (OS nº ${antes.map((o) => os4(o.numero)).join(", ")}). Verifique o que está danificando a peça.`, []]);
  });
  if (categoria && categoria !== CATEGORIA_PREVENTIVA && aeronave.trim()) {
    const doModelo = todas.filter((o) => normalizar(o.aeronave) === normalizar(aeronave) && o.categoria === categoria && agora - o.data <= 60 * DIA);
    const series = new Set([...doModelo.map((o) => normalizar(o.serie)), normalizar(serie)]);
    if (series.size >= 3) al.push(["Padrão da frota", `"${categoria}" em ${series.size} equipamentos ${aeronave} nos últimos 60 dias. Pode ser defeito do modelo ou de lote.`, []]);
  }
  return al.map(([titulo, texto, ver]) => ({ titulo, texto, resumo: `${titulo}: ${texto}` + (ver.length ? ` Verificar: ${ver.join(", ")}.` : "") }));
}

// Estoque (plugin): confere e dá baixa das peças, como o app
async function estoqueDaUnidade(unidade) { return ler("estoque", `unidade=eq.${q(unidade)}&order=nome`); }
function totalPorPeca(l) { const t = {}; l.forEach((p) => { const k = normalizar(p.nome); t[k] = (t[k] || 0) + Number(p.quantidade); }); return t; }
function conferirPecas(itens, pecas) {
  Object.entries(totalPorPeca(pecas)).forEach(([k, qtd]) => {
    const it = itens.find((i) => normalizar(i.nome) === k);
    if (!it) throw new Error(`"${pecas.find((p) => normalizar(p.nome) === k).nome}" não está no estoque desta unidade.`);
    if (qtd > it.quantidade) throw new Error(`Só há ${it.quantidade} de "${it.nome}" no estoque desta unidade.`);
  });
}
async function baixarPecas(itens, pecas, numero, unidadeNome) {
  for (const [k, qtd] of Object.entries(totalPorPeca(pecas))) {
    const it = itens.find((i) => normalizar(i.nome) === k); if (!it) continue;
    const saldo = it.quantidade - qtd;
    await mudar("estoque", "id=eq." + q(it.id), { quantidade: saldo });
    await criar("movimentos", { id: crypto.randomUUID(), empresa: estado.eu.empresa, item: it.id, nome: it.nome, unidade: it.unidade, tipo: "Saída",
      qtd: -qtd, saldo, obs: "OS nº " + os4(numero), por: estado.eu.nome, em: Date.now(), os: numero });
    if (saldo <= it.minimo) await novoAviso(numero, "Estoque baixo: " + it.nome, `Restam ${saldo} na unidade ${unidadeNome} (mínimo ${it.minimo}).`, "estoque");
  }
}

// Grava a OS inteira de volta (as colunas de busca acompanham o JSON, como no app)
async function gravarOs(o) {
  await mudar("ordens", `numero=eq.${Math.trunc(Number(o.numero)) || 0}`, { status: o.status, unidade: o.unidadeId || null, serie: o.serie, cliente: o.cliente, dados: o });
}
async function lerOs(numero) {
  const [linha] = await ler("ordens", "numero=eq." + (Math.trunc(Number(numero)) || 0));
  if (!linha) throw new Error("OS não encontrada.");
  return osDe(linha);
}
const evento = (status, obs) => ({ status, obs, por: estado.eu.nome, em: Date.now() });

// ======================= Registrar OS =======================
async function registrar() {
  const [unidades, pessoas, rg, ativos, todas] = await Promise.all([ler("unidades", "order=nome"), ler("perfis", "ativo=eq.true&excluido=eq.false&order=nome"),
    regrasDaOficina(), pluginsAtivos(), ler("ordens", "order=numero.desc").then((l) => l.map(osDe))]);
  const comEstoque = ativos.has("estoque"), comFotos = ativos.has("fotos"), comClientes = ativos.has("clientes");
  const cadastro = comClientes ? (await ler("clientes", "order=nome")).map(clienteDe).filter((c) => c.ativo !== false) : [];
  const mecanicos = pessoas.filter((p) => p.papel === "TECNICO" || p.papel === "ADM");
  const fotos = []; // { blob, url }
  let pecas = [{ nome: "", quantidade: 1 }], semPecas = false, itensEstoque = [];
  $("#conteudo").innerHTML = msgHtml() + `<h1>Registrar OS</h1><p class="sub">Entrada do equipamento na oficina. Assinada com a senha do mecânico, como no app.</p>
    <div class="cartao"><div class="dois">
      <label class="campo">Unidade *<select id="uni">${unidades.map((u) => `<option value="${esc(u.id)}" ${u.id === estado.eu.unidade ? "selected" : ""}>${esc(u.nome)}</option>`).join("")}</select></label>
      <label class="campo">Frota / SN *<input id="serie" placeholder="Ao digitar, busca o histórico"></label>
      <label class="campo">Cliente *${comClientes ? " (digite para buscar no cadastro)" : ""}<input id="cliente" ${comClientes ? 'list="listaClientes" autocomplete="off"' : ""}></label>
      <label class="campo">Telefone / WhatsApp * (com DDD)<input id="tel" inputmode="tel"></label>
      <label class="campo">Equipamento *<input id="equip" placeholder="Marca e modelo"></label>
      <label class="campo">Tipo de manutenção *<select id="tipo"><option value="">Escolha…</option><option value="Corretiva">Corretiva</option><option value="Preventiva">Preventiva</option></select></label>
    </div>
    <div id="dica"></div><div id="frotaCli"></div>
    ${comClientes ? `<datalist id="listaClientes">${cadastro.map((c) => `<option value="${esc(c.nome)}">${esc([c.telefone, pl((c.frota || []).length, "equipamento", "equipamentos")].filter(Boolean).join(" · "))}</option>`).join("")}</datalist>` : ""}
    <label class="campo" id="lcat">Categoria do problema *<select id="cat"><option value="">Escolha…</option>${Object.keys(rg.categorias).map((c) => `<option>${esc(c)}</option>`).join("")}</select></label>
    <label class="campo" id="lprob">Problema / quadro apresentado *<textarea id="prob" rows="3"></textarea></label></div>
    <div class="cartao"><b>Peças trocadas</b>${comEstoque ? '<p class="muted">Estoque ativo: escolha as peças do estoque da unidade.</p>' : ""}
      <div id="pecas"></div><button class="btn linha2" id="maisPeca">+ Peça</button>
      <label style="margin-left:14px"><input type="checkbox" id="semPecas"> Nenhuma peça trocada</label></div>
    ${comFotos ? `<div class="cartao"><b>Fotos do equipamento *</b><p class="muted">Pelo menos uma. Ficam guardadas na nuvem da empresa (pasta privada).</p>
      <input type="file" id="fotos" accept="image/jpeg,image/png" multiple><div id="miniaturas" style="display:flex;gap:10px;flex-wrap:wrap;margin-top:10px"></div></div>` : ""}
    <div class="cartao"><label class="campo">Mecânico responsável (assina com a senha dele) *<select id="mec">${mecanicos.map((p) => `<option value="${esc(p.id)}" ${p.id === estado.eu.id ? "selected" : ""}>${esc(p.nome)}</option>`).join("")}</select></label>
      <div id="alertas"></div><div id="erro" class="msg erro" style="display:none"></div>
      <button class="btn" id="salvar" style="width:100%;padding:14px">Assinar e salvar</button></div>`;

  const pintarPecas = () => {
    $("#pecas").innerHTML = semPecas ? "" : avisoEstoqueVazio() + pecas.map((p, i) => `<div class="linha" style="gap:8px">
      ${comEstoque ? `<select data-n="${i}" style="flex:1;padding:9px;border:1.5px solid #C7CCD6;border-radius:10px"><option value="">Escolha a peça…</option>${itensEstoque.map((it) => `<option ${normalizar(it.nome) === normalizar(p.nome) ? "selected" : ""}>${esc(it.nome)}</option>`).join("")}</select>`
        : `<input data-n="${i}" value="${esc(p.nome)}" placeholder="Peça ${i + 1}" list="pecasUsadas" style="flex:1;padding:9px;border:1.5px solid #C7CCD6;border-radius:10px">`}
      <input data-q="${i}" type="number" min="1" value="${p.quantidade}" style="width:80px;padding:9px;border:1.5px solid #C7CCD6;border-radius:10px">
      <button class="btn perigo" data-x="${i}">×</button></div>`).join("") +
      `<datalist id="pecasUsadas">${[...new Set(todas.flatMap((o) => (o.pecas || []).map((p) => p.nome)))].slice(0, 300).map((n) => `<option value="${esc(n)}">`).join("")}</datalist>`;
    document.querySelectorAll("[data-n]").forEach((e) => e.oninput = e.onchange = () => { pecas[e.dataset.n].nome = e.value; });
    document.querySelectorAll("[data-q]").forEach((e) => e.oninput = () => { pecas[e.dataset.q].quantidade = Math.max(1, parseInt(e.value) || 1); });
    document.querySelectorAll("[data-x]").forEach((b) => b.onclick = () => { pecas.splice(Number(b.dataset.x), 1); if (!pecas.length) pecas.push({ nome: "", quantidade: 1 }); pintarPecas(); });
    $("#maisPeca").style.display = semPecas ? "none" : "";
  };
  const carregarEstoque = async () => { if (comEstoque) { itensEstoque = await estoqueDaUnidade($("#uni").value); pintarPecas(); } };
  const avisoEstoqueVazio = () => comEstoque && !semPecas && !itensEstoque.length
    ? `<div class="msg erro" style="margin:8px 0">Nenhuma peça cadastrada no estoque desta unidade. ${pode("estoque") ? '<a href="#estoque">Cadastrar peças no Estoque ›</a>' : "Peça ao administrador para cadastrar as peças."} Se não houve troca, marque "Nenhuma peça trocada".</div>` : "";
  $("#uni").onchange = carregarEstoque;
  $("#maisPeca").onclick = () => { pecas.push({ nome: "", quantidade: 1 }); pintarPecas(); };
  $("#semPecas").onchange = (e) => { semPecas = e.target.checked; pintarPecas(); };
  const tipoMudou = () => { const prev = $("#tipo").value === "Preventiva"; $("#lcat").style.display = prev ? "none" : ""; };
  $("#tipo").onchange = tipoMudou;
  // Cliente do cadastro: preenche o telefone e mostra a frota dele
  const clienteEscolhido = () => cadastro.find((c) => normalizar(c.nome) === normalizar($("#cliente").value));
  if (comClientes) $("#cliente").oninput = () => {
    const c = clienteEscolhido();
    if (c && c.telefone && !$("#tel").value) $("#tel").value = c.telefone;
    $("#frotaCli").innerHTML = c && (c.frota || []).length ? `<p class="muted" style="margin:0 0 6px">Frota de ${esc(c.nome)}:</p>${c.frota.map((e, i) => `<button class="aba" data-eq="${i}" style="margin:0 6px 8px 0">${esc(e.modelo)} · ${esc(e.serie)}</button>`).join("")}`
      : c ? "" : $("#cliente").value.trim().length >= 2 ? '<p class="muted">Cliente novo: entra no cadastro quando a OS for salva.</p>' : "";
    document.querySelectorAll("[data-eq]").forEach((b) => b.onclick = () => { const e = c.frota[b.dataset.eq]; $("#equip").value = e.modelo; $("#serie").value = e.serie; });
  };
  // Frota / SN conhecida: oferece preencher o resto
  $("#serie").onchange = () => {
    const sn = normalizar($("#serie").value);
    const dono = sn && cadastro.find((c) => (c.frota || []).some((e) => normalizar(e.serie) === sn));
    if (dono) { const e = dono.frota.find((x) => normalizar(x.serie) === sn);
      $("#dica").innerHTML = `<div class="msg ok">Equipamento cadastrado: ${esc(e.modelo)} · ${esc(dono.nome)}. <button class="btn linha2" id="preencher">Preencher</button></div>`;
      $("#preencher").onclick = () => { $("#cliente").value = dono.nome; $("#tel").value = dono.telefone || $("#tel").value; $("#equip").value = e.modelo; $("#dica").innerHTML = ""; };
      return; }
    const s = sn, ant = s && todas.find((o) => normalizar(o.serie) === s);
    $("#dica").innerHTML = ant ? `<div class="msg ok">Este equipamento já passou pela oficina (OS nº ${os4(ant.numero)}, ${esc(ant.cliente)} — ${esc(ant.aeronave)}). <button class="btn linha2" id="preencher">Preencher</button></div>` : "";
    if (ant) $("#preencher").onclick = () => { $("#cliente").value = ant.cliente; $("#tel").value = ant.telefone || ""; $("#equip").value = ant.aeronave; $("#dica").innerHTML = ""; };
  };
  if (comFotos) $("#fotos").onchange = async (e) => {
    for (const f of e.target.files) { const blob = await reduzirFoto(f); fotos.push({ blob, url: URL.createObjectURL(blob) }); }
    e.target.value = "";
    $("#miniaturas").innerHTML = fotos.map((f, i) => `<div style="position:relative"><img src="${f.url}" style="width:120px;height:90px;object-fit:cover;border-radius:10px"><button class="btn perigo" data-rf="${i}" style="position:absolute;top:4px;right:4px;padding:2px 8px">×</button></div>`).join("");
    document.querySelectorAll("[data-rf]").forEach((b) => b.onclick = () => { fotos.splice(Number(b.dataset.rf), 1); $("#fotos").onchange({ target: { files: [], value: "" } }); });
  };
  pintarPecas(); carregarEstoque();

  $("#salvar").onclick = async () => {
    const v = { cliente: $("#cliente").value.trim(), telefone: $("#tel").value.trim(), aeronave: $("#equip").value.trim(), serie: $("#serie").value.trim(),
      tipo: $("#tipo").value, categoria: $("#cat").value, problema: $("#prob").value.trim(), unidadeId: $("#uni").value };
    const lista = semPecas ? [] : pecas.filter((p) => p.nome.trim() || pecas.length > 1).map((p) => ({ nome: p.nome.trim(), quantidade: p.quantidade }));
    const erro = !v.cliente ? "Informe o cliente." : v.telefone.replace(/\D/g, "").length < 10 ? "Informe o telefone do cliente com DDD."
      : !v.aeronave ? "Informe o equipamento." : !v.serie ? "Informe a frota / nº de série." : !v.unidadeId ? "Escolha a unidade."
      : !v.tipo ? "Escolha: preventiva ou corretiva." : v.tipo === "Corretiva" && !v.categoria ? "Escolha a categoria do problema."
      : v.tipo === "Corretiva" && !v.problema ? "Descreva o problema ou quadro apresentado."
      : !semPecas && (!lista.length || lista.some((p) => !p.nome)) ? 'Preencha o nome de todas as peças ou marque "Nenhuma peça trocada".'
      : comFotos && !fotos.length ? "Adicione pelo menos uma foto do equipamento." : null;
    const mostrar = (m) => { $("#erro").style.display = m ? "block" : "none"; $("#erro").textContent = m || ""; };
    if (erro) return mostrar(erro);
    try { if (comEstoque) conferirPecas(itensEstoque, lista); } catch (e) { return mostrar(e.message); }
    mostrar(null);
    const mec = mecanicos.find((p) => p.id === $("#mec").value);
    pedirSenha("Assinar a entrada", mec, async () => {
      $("#salvar").disabled = true; $("#salvar").textContent = "Salvando…";
      try {
        const nomes = []; for (const f of fotos) nomes.push(await enviarFoto(f.blob));
        const numero = Number(await http("POST", "/rest/v1/rpc/proxima_os", {}));
        const uni = unidades.find((u) => u.id === v.unidadeId);
        const categoria = v.tipo === "Preventiva" ? CATEGORIA_PREVENTIVA : v.categoria;
        const alertas = analisar(v.serie, v.aeronave, categoria, lista, todas, rg);
        const agora = Date.now();
        const o = {
          numero, data: hojeUtc(), aeronave: v.aeronave, cliente: v.cliente, tipo: v.tipo, problema: v.problema, pecas: lista,
          tecnicoId: mec.id, tecnicoNome: mec.nome, registradaPorNome: estado.eu.nome, assinadaEm: agora, fotos: nomes, serie: v.serie,
          unidadeId: uni.id, unidadeNome: uni.nome, categoria, retorno: alertas.some((a) => a.titulo === "Retorno"), alertas: alertas.map((a) => a.resumo),
          versoes: [], autorizada: !comEstoque,
          orcamento: comEstoque ? { min: 0, desconto: 0, enviadoEm: 0, aprovadoPor: "", aprovadoVia: "", aprovadoEm: 0, registradoPor: "", itens: [], hora: 0, recusadoMotivo: "", recusadoEm: 0 } : null,
          cobranca: null, acompanhamento: "", pedidoVolta: null, telefone: v.telefone,
          status: comEstoque ? "AguardandoAutorizacao" : "Recebido",
          historico: [{ status: "Recebido", obs: "Equipamento recebido na unidade " + uni.nome, por: estado.eu.nome, em: agora },
            ...(comEstoque ? [{ status: "AguardandoAutorizacao", obs: "Na fila: aguardando o cliente aprovar o orçamento", por: estado.eu.nome, em: agora }] : [])],
          finalizacao: null, entrega: null, editadaPorNome: "", editadaEm: 0, confirmadaPorNome: "", proposta: null, propostaPorNome: "", propostaEm: 0,
        };
        await criar("ordens", { empresa: estado.eu.empresa, numero, status: o.status, unidade: uni.id, serie: o.serie, cliente: o.cliente, dados: o });
        if (comEstoque) await baixarPecas(itensEstoque, lista, numero, uni.nome);
        for (const a of alertas) await novoAviso(numero, `${a.titulo} · OS nº ${os4(numero)}`, `${v.cliente} — ${v.aeronave} série ${v.serie}: ${a.texto}`, "retorno");
        await auditarAqui(`Registrou a OS (${v.cliente} — ${v.aeronave}, ${uni.nome}) pelo painel web`, numero);
        if (comClientes) await cadastrarDaOs(o, cadastro);
        $("#conteudo").innerHTML = `<div class="cartao" style="text-align:center;padding:48px">
          <div class="ok-circulo"></div><h1>OS registrada</h1>
          <p class="sub">OS nº ${os4(numero)} · ${esc(v.cliente)} · ${esc(v.aeronave)}</p>
          ${alertas.length ? `<div class="msg erro" style="text-align:left">${alertas.map((a) => esc(a.resumo)).join("<br>")}</div>` : ""}
          <a class="btn" href="#os/${Number(numero)}" style="text-decoration:none;display:inline-block">Abrir a OS</a>
          <a class="btn linha2" href="#andamento" style="text-decoration:none;display:inline-block;margin-left:8px">Voltar ao andamento</a>
          <button class="btn linha2" id="outra">Registrar nova OS</button></div>`;
        $("#outra").onclick = () => registrar();
      } catch (e) { $("#salvar").disabled = false; $("#salvar").textContent = "Assinar e salvar"; mostrar(e.message); }
    });
  };
}

// ======================= OS: detalhe com etapas =======================
async function verOs(numero) {
  const [o, ativos, rg] = await Promise.all([lerOs(numero), pluginsAtivos(), regrasDaOficina()]);
  const f = o.finalizacao, en = o.entrega, adm = ehAdm();
  const mascara = (c) => { const n = (c || "").replace(/\D/g, ""); return n.length === 11 ? `${n.slice(0, 3)}.***.***-${n.slice(9)}` : ""; };
  const item = (r, v) => v ? `<div>${r}</div><div>${esc(v).replace(/\n/g, "<br>")}</div>` : "";
  const g = GRUPO[o.status] ?? 0, aberta = o.status !== "Entregue";
  const etapas = ["Recebido", "Em trabalho", "Pronto", "Entregue"];
  const linhaEtapas = `<div style="display:flex;align-items:center;margin:8px 0 18px">${etapas.map((e, i) => `
    <div style="text-align:center;flex:none;width:110px"><div style="width:${i === g ? 22 : 14}px;height:${i === g ? 22 : 14}px;border-radius:50%;margin:0 auto;background:${i <= g ? "var(--verde)" : "#C7CCD6"}"></div>
    <div style="font-size:13px;margin-top:6px;${i === g ? "font-weight:700" : "color:var(--cinza)"}">${e}</div></div>
    ${i < 3 ? `<div style="flex:1;height:4px;background:${i < g ? "var(--verde)" : "#E3E7EF"};margin-bottom:22px"></div>` : ""}`).join("")}</div>`;
  const proximo = !aberta ? null : o.status === "Pronto" ? ["Entregar ao cliente", "entregar"]
    : g === 1 && o.autorizada ? ["Finalizar serviço", "finalizar"]
    : g === 0 && o.autorizada ? ["Em trabalho", "EmManutencao"] : g === 0 ? ["Diagnóstico", "EmDiagnostico"] : null;
  const pv = o.pedidoVolta;
  $("#conteudo").innerHTML = msgHtml() + `<p class="muted"><a href="#andamento" id="voltarOs">‹ Voltar</a></p>
    <h1>OS nº ${os4(o.numero)} ${selo(o.status)}</h1><p class="sub">${esc(o.unidadeNome)} · entrada assinada por ${esc(o.tecnicoNome)}</p>
    ${pv ? `<div class="cartao atencao"><b>Pedido para voltar para "${esc((STATUS[pv.destino] || [pv.destino])[0])}"</b><div class="muted">${esc(pv.por)} · ${dataHora(pv.em)}</div>
      <p>Justificativa: ${esc(pv.motivo)}</p>${adm ? `<button class="btn" id="autorizar">Autorizar</button><button class="btn linha2" id="recusar">Recusar</button>` : '<p class="muted">Aguardando o administrador.</p>'}</div>` : ""}
    ${aberta ? `<div class="cartao">${linhaEtapas}
      ${proximo ? `<button class="btn" id="avancar" style="width:100%;padding:16px;font-size:17px">Avançar: ${esc(proximo[0])} ›</button>`
        : `<p style="color:var(--amarelo)">Aguardando o cliente aprovar o orçamento para começar a manutenção${ativos.has("estoque") && pode("financeiro") ? " (veja Orçamento abaixo)" : ""}.</p>`}
      <div style="display:flex;justify-content:space-between;margin-top:10px">
        <span>${(g === 1 || o.status === "Pronto") && !pv ? `<button class="btn linha2" id="voltar">‹ ${adm ? "Voltar etapa" : "Pedir para voltar etapa"}</button>` : ""}</span>
        <span>${g === 1 ? `<button class="btn linha2" id="pausar">Pausar (aguardando)</button>` : ""}</span></div></div>` : '<p class="muted">Registro encerrado: só consulta.</p>'}
    <div class="cartao"><div class="kv">${item("Data de entrada", data(o.data))}${item("Cliente", o.cliente)}${item("Telefone", o.telefone)}${item("Equipamento", o.aeronave)}${item("Frota / SN", o.serie)}
      ${item("Manutenção", (o.tipo === "Corretiva" ? "Corretiva" : "Preventiva") + (o.categoria ? " · " + o.categoria : ""))}${item("Problema", o.problema)}
      ${item("Peças", (o.pecas || []).map((p) => `${p.quantidade}× ${p.nome}`).join("\n") || "Nenhuma")}${item("Alertas", (o.alertas || []).join("\n"))}</div>
      <div id="fotosOs" style="display:flex;gap:10px;flex-wrap:wrap;margin-top:12px"></div></div>
    ${f ? `<div class="cartao"><b>Finalização</b><div class="kv" style="margin-top:8px">${item("Serviço executado", f.servico)}${item("Mão de obra", Math.floor(f.minutos / 60) + " h " + (f.minutos % 60 ? (f.minutos % 60) + " min" : ""))}
      ${item("Teste de funcionamento", (f.testeVoo ? "Sim" : "Não") + (f.testeVooObs ? " — " + f.testeVooObs : ""))}${item("Peças adicionais", (f.pecasExtras || []).map((p) => `${p.quantidade}× ${p.nome}`).join("\n"))}
      ${item("Checklist", (f.checklist || []).map((c) => (c.ok ? "OK · " : "Problema · ") + c.nome).join("\n"))}${item("Observações", f.obs)}${item("Finalizada por", f.tecnicoNome + " em " + dataHora(f.assinadaEm))}</div></div>` : ""}
    ${en ? `<div class="cartao"><b>Retirada</b><div class="kv" style="margin-top:8px">${item("Retirado por", en.retiradoPor + (en.cpf ? " · CPF " + mascara(en.cpf) : ""))}${item("Em nome de", en.terceiro ? en.proprietario : "")}${item("Quando", dataHora(en.em))}</div></div>` : ""}
    <div id="financeiroOs"></div>
    <div class="cartao"><b>Andamento</b>${(o.historico || []).slice().reverse().map((h) => `<div class="linha"><div class="cresce"><b>${esc((STATUS[h.status] || [h.status])[0])}</b> · ${dataHora(h.em)}<div class="muted">${esc(h.obs)} — por ${esc(h.por)}</div></div></div>`).join("")}</div>`;
  $("#voltarOs").onclick = (ev) => { if (history.length > 1) { ev.preventDefault(); history.back(); } };
  if (ativos.has("estoque") && pode("financeiro")) financeiroDaOs(o).catch((e) => { $("#financeiroOs").innerHTML = `<div class="msg erro">${esc(e.message)}</div>`; });
  // Fotos (baixadas da pasta privada só agora)
  (o.fotos || []).forEach(async (nome) => { const u = await urlDaFoto(nome); if (u) $("#fotosOs")?.insertAdjacentHTML("beforeend", `<a href="${u}" target="_blank"><img src="${u}" style="width:160px;height:120px;object-fit:cover;border-radius:10px"></a>`); });

  const mudarStatus = (status, obs, aviso) => acao(async () => {
    const atual = await lerOs(o.numero);
    if (atual.status === "Entregue") throw new Error("Essa OS já foi entregue.");
    atual.status = status; atual.historico = [...(atual.historico || []), evento(status, obs)];
    await gravarOs(atual);
    await auditarAqui(`Mudou o status para ${(STATUS[status] || [status])[0]}: ${obs}`, o.numero);
  }, aviso);
  if ($("#avancar")) $("#avancar").onclick = () => confirmar("Avançar etapa", `Deseja mesmo avançar a OS nº ${os4(o.numero)} para "${esc(proximo[0])}"?`, "Sim, avançar", () => {
    if (proximo[1] === "finalizar") return finalizarOs(o, ativos, rg);
    if (proximo[1] === "entregar") return aviso("A retirada é feita no app: quem retira assina na tela do celular.", "erro"), desenhar();
    const st = proximo[1], rot = STATUS[st][0];
    pedirTexto(rot, "", "Observação (opcional)", "Confirmar", false, (obs) => mudarStatus(st, obs ? `${rot}: ${obs}` : rot, `OS nº ${os4(o.numero)}: ${rot}.`));
  });
  if ($("#pausar")) $("#pausar").onclick = () => {
    const m = abrirModal(`<h2>Pausar (aguardando)</h2><label class="campo">Motivo<select id="st"><option value="AguardandoPeca">Aguardando peça</option><option value="Aguardando">Aguardando (outro motivo)</option></select></label>
      <label class="campo">O que falta / observação *<textarea id="t" rows="3"></textarea></label><div id="e" class="msg erro" style="display:none"></div>
      <button class="btn" id="ok">Salvar</button><button class="btn linha2" id="no">Cancelar</button>`);
    m.querySelector("#no").onclick = () => m.remove();
    m.querySelector("#ok").onclick = () => { const t = m.querySelector("#t").value.trim(), st = m.querySelector("#st").value;
      if (!t) { const d = m.querySelector("#e"); d.style.display = "block"; d.textContent = "Informe a observação do andamento."; return; }
      m.remove(); mudarStatus(st, t, `OS nº ${os4(o.numero)}: ${STATUS[st][0]}.`); };
  };
  const destino = o.status === "Pronto" ? "EmManutencao" : "Recebido";
  if ($("#voltar")) $("#voltar").onclick = () => adm
    ? pedirTexto("Voltar etapa", `A OS volta para "${STATUS[destino][0]}".`, "Motivo *", "Voltar etapa", true, (motivo) => acao(async () => {
        const atual = await lerOs(o.numero);
        atual.status = destino; atual.historico = [...(atual.historico || []), evento(destino, "Voltou etapa: " + motivo)];
        await gravarOs(atual); await auditarAqui(`Voltou a OS para ${STATUS[destino][0]}: ${motivo}`, o.numero);
      }, `OS voltou para ${STATUS[destino][0]}.`))
    : pedirTexto("Voltar etapa", `O pedido vai para o administrador. A OS só volta para "${STATUS[destino][0]}" quando ele autorizar.`, "Justificativa (obrigatória)", "Enviar pedido", true, (motivo) => acao(async () => {
        const atual = await lerOs(o.numero);
        if (atual.pedidoVolta) throw new Error("Já existe um pedido aguardando o administrador.");
        atual.pedidoVolta = { destino, motivo, por: estado.eu.nome, em: Date.now() };
        await gravarOs(atual);
        await novoAviso(o.numero, `Pedido para voltar etapa · OS nº ${os4(o.numero)}`, `${estado.eu.nome} pediu para voltar para "${STATUS[destino][0]}": ${motivo}`, "decisao");
        await auditarAqui(`Pediu para voltar a OS para ${STATUS[destino][0]}: ${motivo}`, o.numero);
      }, "Pedido enviado ao administrador."));
  if ($("#autorizar")) $("#autorizar").onclick = () => acao(async () => {
    const atual = await lerOs(o.numero), p = atual.pedidoVolta; if (!p) throw new Error("Não há pedido para esta OS.");
    atual.status = p.destino; atual.pedidoVolta = null;
    atual.historico = [...(atual.historico || []), evento(p.destino, `Voltou etapa (pedido de ${p.por}, autorizado por ${estado.eu.nome}): ${p.motivo}`)];
    await gravarOs(atual); await auditarAqui(`Autorizou a OS voltar para ${STATUS[p.destino][0]} (pedido de ${p.por})`, o.numero);
  }, "Volta de etapa autorizada.");
  if ($("#recusar")) $("#recusar").onclick = () => acao(async () => {
    const atual = await lerOs(o.numero), p = atual.pedidoVolta; if (!p) throw new Error("Não há pedido para esta OS.");
    atual.pedidoVolta = null; await gravarOs(atual);
    await auditarAqui(`Recusou o pedido de ${p.por} para voltar a OS para ${STATUS[p.destino][0]}`, o.numero);
  }, "Pedido recusado: a OS continua onde está.");
}

// ======================= Estoque e Financeiro (plugin) =======================
const reais = (v) => Number(v || 0).toLocaleString("pt-BR", { style: "currency", currency: "BRL" });
const num = (t) => Number(String(t ?? "").replace(/\./g, "").replace(",", ".")) || 0;
const FORMAS = [["Pix", "Pix"], ["Dinheiro", "Dinheiro"], ["CartaoDebito", "Cartão de débito"], ["CartaoCredito", "Cartão de crédito"], ["Boleto", "Boleto"], ["Transferencia", "Transferência"]];
const formaRot = (f) => (FORMAS.find(([k]) => k === f) || [f, f])[1];
function contas(c) {
  const pecas = (c.itens || []).reduce((t, i) => t + i.preco * i.qtd, 0), mao = (c.hora || 0) * (c.min || 0) / 60;
  const total = Math.max(0, pecas + mao - (c.desconto || 0)), pago = (c.pagamentos || []).reduce((t, p) => t + p.valor, 0);
  return { pecas, mao, total, pago, saldo: Math.max(0, total - pago) };
}
async function valoresHora() { const [l] = await ler("config", "chave=eq.valor_hora"); return { existe: !!l, valor: l?.valor || {} }; }
const precificar = (itens, pecas) => Object.entries(totalPorPeca(pecas)).map(([k, n]) => {
  const it = itens.find((i) => normalizar(i.nome) === k);
  return { nome: it?.nome || pecas.find((p) => normalizar(p.nome) === k).nome, qtd: n, preco: it?.preco || 0, custo: it?.custo || 0 };
});
const horasTxt = (min) => `${Math.floor(min / 60)} h${min % 60 ? " " + (min % 60) + " min" : ""}`;
async function movimento(it, tipo, qtd, saldo, obs, os = 0) {
  await criar("movimentos", { id: crypto.randomUUID(), empresa: estado.eu.empresa, item: it.id, nome: it.nome, unidade: it.unidade, tipo, qtd, saldo, obs, por: estado.eu.nome, em: Date.now(), os });
}

async function estoqueTela() {
  if (!pode("estoque") || !(await pluginsAtivos()).has("estoque")) throw new Error("Sem permissão. Fale com o suporte SYNCRONAG.");
  const [unidades, itens, movs] = await Promise.all([ler("unidades", "order=nome"), ler("estoque", "order=nome"), ler("movimentos", "order=em.desc&limit=40")]);
  if (!unidades.length) throw new Error("Crie uma unidade em Configurações antes de cadastrar peças.");
  estado.uniEstoque = unidades.some((u) => u.id === estado.uniEstoque) ? estado.uniEstoque : unidades[0].id;
  const uni = estado.uniEstoque, daqui = itens.filter((i) => i.unidade === uni), uniNome = (id) => unidades.find((u) => u.id === id)?.nome || "";
  const baixo = daqui.filter((i) => i.quantidade <= i.minimo).length;
  const campo = (id, rot, tipo = "text", extra = "") => `<label class="campo">${rot}<input id="${id}" type="${tipo}" ${extra}></label>`;
  $("#conteudo").innerHTML = msgHtml() + `<h1>Estoque</h1><p class="sub">Peças por unidade. A OS só usa peças cadastradas aqui, e a baixa é automática.</p>
    <div class="cartao"><label class="campo" style="max-width:320px">Unidade<select id="uniEst">${unidades.map((u) => `<option value="${esc(u.id)}" ${u.id === uni ? "selected" : ""}>${esc(u.nome)}</option>`).join("")}</select></label>
      <p class="muted">${pl(daqui.length, "peça cadastrada", "peças cadastradas")}${baixo ? ` · <b style="color:var(--erro)">${pl(baixo, "abaixo do mínimo", "abaixo do mínimo")}</b>` : ""}</p>
      ${daqui.length ? `<table><tr><th>Peça</th><th>Saldo</th><th>Mínimo</th><th>Custo</th><th>Venda</th><th></th></tr>
      ${daqui.map((i) => `<tr><td><b>${esc(i.nome)}</b></td><td style="${i.quantidade <= i.minimo ? "color:var(--erro);font-weight:700" : ""}">${Number(i.quantidade)}</td><td>${Number(i.minimo)}</td>
        <td>${reais(i.custo)}</td><td>${reais(i.preco)}</td><td style="white-space:nowrap"><button class="btn" data-ent="${esc(i.id)}">Entrada</button><button class="btn linha2" data-aj="${esc(i.id)}">Ajustar</button><button class="btn linha2" data-pr="${esc(i.id)}">Preços</button></td></tr>`).join("")}</table>`
        : '<p class="muted">Nenhuma peça nesta unidade ainda. Cadastre a primeira abaixo.</p>'}</div>
    <div class="cartao"><b>Cadastrar peça em ${esc(uniNome(uni))}</b><div class="dois" style="margin-top:10px">
      ${campo("pNome", "Nome da peça *")}${campo("pQtd", "Quantidade que está entrando *", "number", 'min="1"')}
      ${campo("pCusto", "Custo (R$) *", "text", 'inputmode="decimal" placeholder="0,00"')}${campo("pPreco", "Preço de venda (R$) *", "text", 'inputmode="decimal" placeholder="0,00"')}
      ${campo("pMin", "Estoque mínimo (avisa quando chegar nele)", "number", 'min="0" value="0"')}</div>
      <button class="btn" id="cadPeca">Cadastrar peça</button></div>
    <div class="cartao"><b>Últimas movimentações</b>${movs.length ? `<table><tr><th>Quando</th><th>Peça</th><th>Unidade</th><th>Tipo</th><th>Qtd</th><th>Saldo</th><th>Obs.</th><th>Por</th></tr>
      ${movs.map((m) => `<tr><td>${dataHora(m.em)}</td><td>${esc(m.nome)}</td><td>${esc(uniNome(m.unidade))}</td><td>${esc(m.tipo)}</td><td>${Number(m.qtd) > 0 ? "+" : ""}${Number(m.qtd)}</td><td>${Number(m.saldo)}</td><td>${esc(m.obs)}</td><td>${esc(m.por)}</td></tr>`).join("")}</table>` : '<p class="muted">Nenhuma movimentação.</p>'}</div>`;
  $("#uniEst").onchange = () => { estado.uniEstoque = $("#uniEst").value; estoqueTela(); };
  $("#cadPeca").onclick = () => { const n = $("#pNome").value.trim();
    acao(async () => {
      const qtd = parseInt($("#pQtd").value) || 0, custo = num($("#pCusto").value), preco = num($("#pPreco").value), min = parseInt($("#pMin").value) || 0;
      if (n.length < 2) throw new Error("Digite o nome da peça.");
      if (qtd <= 0) throw new Error("Informe a quantidade que está entrando.");
      if (custo < 0 || preco <= 0) throw new Error("Informe o custo e o preço de venda da peça.");
      if (min < 0) throw new Error("Estoque mínimo inválido.");
      if (daqui.some((i) => normalizar(i.nome) === normalizar(n))) throw new Error('Essa peça já existe no estoque da unidade. Use "Entrada" nela.');
      const it = { id: crypto.randomUUID(), empresa: estado.eu.empresa, unidade: uni, nome: n, quantidade: qtd, minimo: min, custo, preco };
      await criar("estoque", it); await movimento(it, "Entrada", qtd, qtd, "Cadastro da peça");
      await auditarAqui(`Cadastrou a peça ${n} no estoque (${qtd} un., ${uniNome(uni)}) pelo painel web`);
    }, `${n} cadastrada.`); };
  const peca = (id) => daqui.find((i) => i.id === id);
  document.querySelectorAll("[data-ent]").forEach((b) => b.onclick = () => { const it = peca(b.dataset.ent);
    const m = abrirModal(`<h2>Entrada: ${esc(it.nome)}</h2><p class="muted">Saldo atual: ${Number(it.quantidade)}</p>${campo("q", "Quantidade que está entrando *", "number", 'min="1"')}${campo("o", "Origem (nota, fornecedor…) *")}
      <button class="btn" id="ok">Dar entrada</button><button class="btn linha2" id="no">Cancelar</button>`);
    m.querySelector("#no").onclick = () => m.remove();
    m.querySelector("#ok").onclick = () => { const qtd = parseInt(m.querySelector("#q").value) || 0, o = m.querySelector("#o").value.trim(); m.remove();
      acao(async () => {
        if (qtd <= 0) throw new Error("Informe a quantidade que está entrando.");
        if (!o) throw new Error("Informe a origem (nota, fornecedor...).");
        const [atual] = await ler("estoque", "id=eq." + q(it.id)); const saldo = atual.quantidade + qtd;
        await mudar("estoque", "id=eq." + q(it.id), { quantidade: saldo }); await movimento(it, "Entrada", qtd, saldo, o);
        await auditarAqui(`Deu entrada de ${qtd} un. de ${it.nome}: ${o}`);
      }, `Entrada de ${qtd} ${it.nome} registrada.`); }; });
  document.querySelectorAll("[data-aj]").forEach((b) => b.onclick = () => { const it = peca(b.dataset.aj);
    const m = abrirModal(`<h2>Ajustar saldo: ${esc(it.nome)}</h2><p class="muted">Use depois de uma contagem física. Saldo no sistema: ${Number(it.quantidade)}</p>
      ${campo("q", "Saldo correto *", "number", `min="0" value="${Number(it.quantidade)}"`)}${campo("o", "Motivo do ajuste *")}${campo("mi", "Estoque mínimo", "number", `min="0" value="${Number(it.minimo)}"`)}
      <button class="btn" id="ok">Salvar</button><button class="btn linha2" id="no">Cancelar</button>`);
    m.querySelector("#no").onclick = () => m.remove();
    m.querySelector("#ok").onclick = () => { const novo = parseInt(m.querySelector("#q").value), o = m.querySelector("#o").value.trim(), mi = parseInt(m.querySelector("#mi").value); m.remove();
      acao(async () => {
        if (!(novo >= 0)) throw new Error("Saldo inválido."); if (!(mi >= 0)) throw new Error("Estoque mínimo inválido.");
        const [atual] = await ler("estoque", "id=eq." + q(it.id));
        if (novo !== atual.quantidade) {
          if (!o) throw new Error("Informe o motivo do ajuste.");
          await mudar("estoque", "id=eq." + q(it.id), { quantidade: novo }); await movimento(it, "Ajuste", novo - atual.quantidade, novo, o);
          await auditarAqui(`Ajustou o saldo de ${it.nome} de ${atual.quantidade} para ${novo}: ${o}`);
        }
        if (mi !== atual.minimo) { await mudar("estoque", "id=eq." + q(it.id), { minimo: mi }); await auditarAqui(`Alterou o estoque mínimo de ${it.nome} para ${mi}`); }
      }, `${it.nome} atualizada.`); }; });
  document.querySelectorAll("[data-pr]").forEach((b) => b.onclick = () => { const it = peca(b.dataset.pr), br = (v) => Number(v).toFixed(2).replace(".", ",");
    const m = abrirModal(`<h2>Preços: ${esc(it.nome)}</h2>${campo("c", "Custo (R$) *", "text", `inputmode="decimal" value="${br(it.custo)}"`)}${campo("p", "Preço de venda (R$) *", "text", `inputmode="decimal" value="${br(it.preco)}"`)}
      <p class="muted">OS com orçamento já aprovado mantêm o preço aprovado.</p><button class="btn" id="ok">Salvar</button><button class="btn linha2" id="no">Cancelar</button>`);
    m.querySelector("#no").onclick = () => m.remove();
    m.querySelector("#ok").onclick = () => { const c = num(m.querySelector("#c").value), p = num(m.querySelector("#p").value); m.remove();
      acao(async () => {
        if (c < 0 || p <= 0) throw new Error("Informe o custo e o preço de venda.");
        await mudar("estoque", "id=eq." + q(it.id), { custo: c, preco: p });
        await auditarAqui(`Alterou os preços de ${it.nome} (custo ${reais(c)}, venda ${reais(p)})`);
      }, "Preços salvos."); }; });
}

async function financeiroTela() {
  if (!pode("financeiro") || !(await pluginsAtivos()).has("estoque")) throw new Error("Sem permissão. Fale com o suporte SYNCRONAG.");
  const [unidades, linhas, vh] = await Promise.all([ler("unidades", "order=nome"), ler("ordens", "order=numero.desc"), valoresHora()]);
  const ordens = linhas.map(osDe), d = new Date(), iniMes = new Date(d.getFullYear(), d.getMonth(), 1).getTime();
  const aguardando = ordens.filter((o) => o.status === "AguardandoAutorizacao");
  const cobradas = ordens.filter((o) => o.cobranca).map((o) => ({ o, c: contas(o.cobranca) }));
  const aReceber = cobradas.filter((x) => x.c.saldo > 0.005);
  const recebidoMes = cobradas.flatMap((x) => x.o.cobranca.pagamentos || []).filter((p) => p.em >= iniMes).reduce((t, p) => t + p.valor, 0);
  const faturadoMes = cobradas.filter((x) => (x.o.finalizacao?.assinadaEm || 0) >= iniMes);
  const lucroMes = faturadoMes.reduce((t, x) => t + x.c.total - x.o.cobranca.itens.reduce((s, i) => s + i.custo * i.qtd, 0), 0);
  const br = (v) => Number(v || 0).toFixed(2).replace(".", ",");
  $("#conteudo").innerHTML = msgHtml() + `<h1>Financeiro</h1><p class="sub">Orçamentos, cobranças e valor da hora de mão de obra.</p>
    <div class="grade kpis" style="display:grid;grid-template-columns:repeat(4,1fr);gap:12px">
      ${[["A receber", reais(aReceber.reduce((t, x) => t + x.c.saldo, 0)), pl(aReceber.length, "OS", "OS")], ["Recebido no mês", reais(recebidoMes), ""],
        ["Faturado no mês", reais(faturadoMes.reduce((t, x) => t + x.c.total, 0)), "lucro bruto " + reais(lucroMes)], ["Aguardando aprovação", aguardando.length, "orçamentos"]]
        .map(([r, v, s]) => `<div class="cartao" style="margin:0"><div class="muted">${r}</div><div style="font-size:24px;font-weight:800">${v}</div><div class="muted">${s}</div></div>`).join("")}</div>
    <div class="cartao"><b>Valor da hora de mão de obra</b><p class="muted">Usado no orçamento e na cobrança. Orçamentos aprovados mantêm o valor da época.</p>
      <table><tr><th>Unidade</th><th>Valor da hora (R$)</th></tr>${unidades.map((u) => `<tr><td>${esc(u.nome)}</td><td><input data-vh="${esc(u.id)}" inputmode="decimal" value="${vh.valor[u.id] ? br(vh.valor[u.id]) : ""}" placeholder="0,00" style="width:140px;padding:8px;border:1.5px solid #C7CCD6;border-radius:10px"></td></tr>`).join("")}</table>
      <button class="btn" id="salvarVh">Salvar valores</button></div>
    <div class="cartao"><b>Aguardando aprovação do cliente</b>${aguardando.length ? aguardando.map((o) => `<a class="linha" href="#os/${Number(o.numero)}" style="text-decoration:none;color:inherit"><div class="cresce"><b>OS nº ${os4(o.numero)}</b> · ${esc(o.cliente)} — ${esc(o.aeronave)}<div class="muted">${o.orcamento?.enviadoEm ? "Orçamento enviado em " + dataHora(o.orcamento.enviadoEm) : o.orcamento?.min ? "Orçamento montado, falta enviar" : "Falta montar o orçamento"}</div></div><span>›</span></a>`).join("") : '<p class="muted">Nenhum.</p>'}</div>
    <div class="cartao"><b>A receber</b>${aReceber.length ? `<table><tr><th>OS</th><th>Cliente</th><th>Total</th><th>Pago</th><th>Saldo</th><th></th></tr>${aReceber.map(({ o, c }) => `<tr><td>${os4(o.numero)}</td><td>${esc(o.cliente)}</td><td>${reais(c.total)}</td><td>${reais(c.pago)}</td><td><b>${reais(c.saldo)}</b></td><td><a href="#os/${Number(o.numero)}">Abrir ›</a></td></tr>`).join("")}</table>` : '<p class="muted">Nada a receber.</p>'}</div>`;
  $("#salvarVh").onclick = () => acao(async () => {
    const valor = { ...vh.valor }, mudou = [];
    document.querySelectorAll("[data-vh]").forEach((e) => { const v = num(e.value); if (e.value.trim() && v <= 0) throw new Error("Valor da hora inválido.");
      if (v > 0 && v !== valor[e.dataset.vh]) { valor[e.dataset.vh] = v; mudou.push(`${unidades.find((u) => u.id === e.dataset.vh)?.nome} ${reais(v)}`); } });
    if (!mudou.length) return;
    if (vh.existe) await mudar("config", `empresa=eq.${q(estado.eu.empresa)}&chave=eq.valor_hora`, { valor });
    else await criar("config", { empresa: estado.eu.empresa, chave: "valor_hora", valor });
    await auditarAqui("Alterou o valor da hora: " + mudou.join(", "));
  }, "Valores da hora salvos.");
}

/** Orçamento e cobrança dentro da OS (ADM com a caixinha Financeiro). */
async function financeiroDaOs(o) {
  const [itens, vh] = await Promise.all([estoqueDaUnidade(o.unidadeId), valoresHora()]);
  const hora = Number(vh.valor[o.unidadeId] || 0), orc = o.orcamento, c = o.cobranca;
  const linhasItens = (l) => l.map((i) => `<tr><td>${Number(i.qtd)}× ${esc(i.nome)}</td><td style="text-align:right">${reais(i.preco)}</td><td style="text-align:right">${reais(i.preco * i.qtd)}</td></tr>`).join("");
  let html = "";
  if (orc && !orc.aprovadoEm && o.status !== "Entregue") {
    const its = precificar(itens, o.pecas || []), conta = contas({ itens: its, hora, min: orc.min, desconto: orc.desconto });
    html += `<div class="cartao"><b>Orçamento</b>${orc.recusadoEm ? `<div class="msg erro">Recusado em ${dataHora(orc.recusadoEm)}: ${esc(orc.recusadoMotivo)}</div>` : ""}
      <table style="margin-top:8px"><tr><th>Peça</th><th style="text-align:right">Unitário</th><th style="text-align:right">Total</th></tr>${linhasItens(its) || '<tr><td colspan="3" class="muted">Sem peças</td></tr>'}
        <tr><td>Mão de obra (${horasTxt(orc.min || 0)} × ${reais(hora)}/h)</td><td></td><td style="text-align:right">${reais(conta.mao)}</td></tr>
        ${orc.desconto ? `<tr><td>Desconto</td><td></td><td style="text-align:right">− ${reais(orc.desconto)}</td></tr>` : ""}<tr><td><b>Total</b></td><td></td><td style="text-align:right"><b>${reais(conta.total)}</b></td></tr></table>
      ${hora ? "" : '<p class="msg erro">Defina o valor da hora desta unidade em <a href="#financeiro">Financeiro</a>.</p>'}
      <div class="dois"><label class="campo">Horas estimadas *<input id="oH" type="number" min="0" value="${Math.floor((orc.min || 0) / 60)}"></label><label class="campo">Minutos<input id="oM" type="number" min="0" max="59" value="${(orc.min || 0) % 60}"></label>
        <label class="campo">Desconto (R$)<input id="oD" inputmode="decimal" value="${orc.desconto ? Number(orc.desconto).toFixed(2).replace(".", ",") : ""}" placeholder="0,00"></label></div>
      <button class="btn linha2" id="oSalvar">Salvar orçamento</button><button class="btn linha2" id="oEnviado">${orc.enviadoEm ? "Enviado em " + dataHora(orc.enviadoEm) : "Marcar como enviado ao cliente"}</button>
      <button class="btn" id="oAprovar">Cliente aprovou</button><button class="btn perigo" id="oRecusar">Cliente recusou</button></div>`;
  } else if (orc?.aprovadoEm && !c) {
    html += `<div class="cartao"><b>Orçamento aprovado</b><p class="muted">Por ${esc(orc.aprovadoPor)} (${esc(orc.aprovadoVia)}) em ${dataHora(orc.aprovadoEm)} · registrado por ${esc(orc.registradoPor)}</p>
      <table><tr><th>Peça</th><th style="text-align:right">Unitário</th><th style="text-align:right">Total</th></tr>${linhasItens(orc.itens || [])}
      <tr><td>Mão de obra (${horasTxt(orc.min)} × ${reais(orc.hora)}/h)</td><td></td><td style="text-align:right">${reais(orc.hora * orc.min / 60)}</td></tr>
      <tr><td><b>Total</b></td><td></td><td style="text-align:right"><b>${reais(contas({ itens: orc.itens, hora: orc.hora, min: orc.min, desconto: orc.desconto }).total)}</b></td></tr></table></div>`;
  }
  if (c) {
    const k = contas(c), sit = k.total <= 0 || k.saldo <= 0.005 ? "Pago" : k.pago > 0 ? "Parcial" : "Pendente";
    html += `<div class="cartao"><b>Cobrança</b> <span class="selo s-${sit === "Pago" ? "trabalho" : "aguardando"}">${sit}</span>
      <table style="margin-top:8px"><tr><th>Item</th><th style="text-align:right">Unitário</th><th style="text-align:right">Total</th></tr>${linhasItens(c.itens || [])}
        <tr><td>Mão de obra (${horasTxt(c.min || 0)} × ${reais(c.hora)}/h)</td><td></td><td style="text-align:right">${reais(k.mao)}</td></tr>
        ${c.desconto ? `<tr><td>Desconto</td><td></td><td style="text-align:right">− ${reais(c.desconto)}</td></tr>` : ""}
        <tr><td><b>Total</b></td><td></td><td style="text-align:right"><b>${reais(k.total)}</b></td></tr><tr><td>Pago</td><td></td><td style="text-align:right">${reais(k.pago)}</td></tr>
        <tr><td><b>Saldo</b></td><td></td><td style="text-align:right"><b>${reais(k.saldo)}</b></td></tr></table>
      ${(c.pagamentos || []).map((p) => `<div class="linha"><div class="cresce">${reais(p.valor)} · ${esc(formaRot(p.forma))}<div class="muted">${dataHora(p.em)} · ${esc(p.por)}${p.obs ? " · " + esc(p.obs) : ""}</div></div></div>`).join("")}
      ${k.saldo > 0.005 ? '<button class="btn" id="pagar">Registrar pagamento</button>' : ""}</div>`;
  }
  $("#financeiroOs").innerHTML = html;
  const lerMin = () => (parseInt($("#oH").value) || 0) * 60 + (parseInt($("#oM").value) || 0);
  const salvar = (texto, ok, muda) => acao(async () => { const atual = await lerOs(o.numero); await muda(atual); await gravarOs(atual); await auditarAqui(texto(atual), o.numero); }, ok);
  if ($("#oSalvar")) $("#oSalvar").onclick = () => { const min = lerMin(), desc = num($("#oD").value);
    salvar(() => `Montou o orçamento (${horasTxt(min)} de mão de obra) pelo painel web`, "Orçamento salvo.", (a) => {
      if (min <= 0) throw new Error("Informe as horas estimadas de mão de obra."); if (desc < 0) throw new Error("Desconto inválido.");
      if (a.orcamento?.aprovadoEm) throw new Error("O orçamento já foi aprovado.");
      a.orcamento = { ...a.orcamento, min, desconto: desc, recusadoEm: 0, recusadoMotivo: "" }; }); };
  if ($("#oEnviado")) $("#oEnviado").onclick = () => salvar(() => "Marcou o orçamento como enviado ao cliente", "Orçamento marcado como enviado.", (a) => {
    if (!a.orcamento?.min) throw new Error("Salve o orçamento com as horas estimadas antes.");
    a.orcamento = { ...a.orcamento, enviadoEm: Date.now() }; a.historico = [...(a.historico || []), evento(a.status, "Orçamento enviado ao cliente")]; });
  if ($("#oAprovar")) $("#oAprovar").onclick = () => {
    const m = abrirModal(`<h2>Cliente aprovou o orçamento</h2><p class="muted">Os valores ficam congelados e a OS vai para "Em trabalho".</p>
      <label class="campo">Quem aprovou *<input id="n" value="${esc(o.cliente)}"></label><label class="campo">Por onde *<select id="v"><option>WhatsApp</option><option>Telefone</option><option>Pessoalmente</option><option>E-mail</option></select></label>
      <button class="btn" id="ok">Registrar aprovação</button><button class="btn linha2" id="no">Cancelar</button>`);
    m.querySelector("#no").onclick = () => m.remove();
    m.querySelector("#ok").onclick = () => { const nome = m.querySelector("#n").value.trim(), via = m.querySelector("#v").value; m.remove();
      salvar(() => `Registrou a aprovação do orçamento por ${nome} (${via})`, "Orçamento aprovado: manutenção autorizada.", async (a) => {
        if (!nome) throw new Error("Informe quem aprovou.");
        if (!a.orcamento?.min) throw new Error("Informe as horas estimadas e salve o orçamento antes de aprovar.");
        if (!hora) throw new Error("Defina o valor da hora desta unidade em Financeiro.");
        const agora = Date.now(), its = precificar(await estoqueDaUnidade(a.unidadeId), a.pecas || []);
        a.autorizada = true; a.status = "EmManutencao";
        a.orcamento = { ...a.orcamento, aprovadoPor: nome, aprovadoVia: via, aprovadoEm: agora, registradoPor: estado.eu.nome, itens: its, hora, recusadoEm: 0, recusadoMotivo: "" };
        a.historico = [...(a.historico || []), { status: "EmManutencao", obs: `Orçamento aprovado por ${nome} (${via}). Manutenção autorizada.`, por: estado.eu.nome, em: agora }];
      }); }; };
  if ($("#oRecusar")) $("#oRecusar").onclick = () => pedirTexto("Cliente recusou", "", "Motivo da recusa *", "Registrar recusa", true, (motivo) =>
    salvar(() => `Registrou a recusa do orçamento: ${motivo}`, "Recusa registrada.", (a) => {
      a.orcamento = { ...a.orcamento, recusadoMotivo: motivo, recusadoEm: Date.now() };
      a.historico = [...(a.historico || []), evento(a.status, "Orçamento recusado: " + motivo)]; }));
  if ($("#pagar")) $("#pagar").onclick = () => {
    const k = contas(c), m = abrirModal(`<h2>Registrar pagamento</h2><p class="muted">Saldo: ${reais(k.saldo)}</p>
      <label class="campo">Valor recebido (R$) *<input id="v" inputmode="decimal" value="${k.saldo.toFixed(2).replace(".", ",")}"></label>
      <label class="campo">Forma *<select id="f">${FORMAS.map(([v, r]) => `<option value="${v}">${r}</option>`).join("")}</select></label><label class="campo">Observação<input id="ob"></label>
      <button class="btn" id="ok">Registrar</button><button class="btn linha2" id="no">Cancelar</button>`);
    m.querySelector("#no").onclick = () => m.remove();
    m.querySelector("#ok").onclick = () => { const v = num(m.querySelector("#v").value), f = m.querySelector("#f").value, ob = m.querySelector("#ob").value.trim(); m.remove();
      salvar(() => `Registrou pagamento de ${reais(v)} (${formaRot(f)})`, "Pagamento registrado.", (a) => {
        if (v <= 0) throw new Error("Informe o valor recebido.");
        const saldo = contas(a.cobranca).saldo; if (v > saldo + 0.005) throw new Error(`Valor maior que o saldo (${reais(saldo)}).`);
        a.cobranca = { ...a.cobranca, pagamentos: [...(a.cobranca.pagamentos || []), { valor: v, forma: f, em: Date.now(), por: estado.eu.nome, obs: ob }] }; }); }; };
}

// ======================= Relatórios (PDF personalizado e Excel) =======================
const MESES = ["janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho", "agosto", "setembro", "outubro", "novembro", "dezembro"];
const diaUtc = (iso) => { const [a, m, d] = iso.split("-").map(Number); return Date.UTC(a, m - 1, d); };
const isoDe = (ms) => new Date(ms).toISOString().slice(0, 10);
const horasDe = (min) => Math.round((min || 0) / 6) / 10;
const grupoStatus = (o) => o.status === "Entregue" ? "Entregue" : o.status === "Pronto" ? "Pronto" : (GRUPO[o.status] ?? 0) === 0 ? "Recebido" : "Em trabalho";
const contar = (lista, chave) => { const m = new Map(); lista.forEach((x) => { const k = chave(x); if (k) m.set(k, (m.get(k) || 0) + 1); }); return [...m].sort((a, b) => b[1] - a[1]); };
const pecasDe = (o) => [...(o.pecas || []), ...(o.finalizacao?.pecasExtras || [])];

async function relatorios() {
  if (!pode("planilhas")) throw new Error("Sem permissão. Fale com o suporte SYNCRONAG.");
  const [linhas, ativos] = await Promise.all([ler("ordens", "order=numero.desc"), pluginsAtivos()]);
  const ordens = linhas.map(osDe), valores = ativos.has("estoque") && pode("financeiro");
  const clientes = [...new Map(ordens.filter((o) => o.cliente).map((o) => [normalizar(o.cliente), { valor: o.cliente, rotulo: o.cliente }])).values()]
    .sort((a, b) => a.valor.localeCompare(b.valor, "pt-BR"));
  const frotas = [...new Map(ordens.filter((o) => o.serie).map((o) => [normalizar(o.serie), { valor: o.serie, rotulo: `${o.serie} · ${o.aeronave} · ${o.cliente}` }])).values()]
    .sort((a, b) => a.valor.localeCompare(b.valor, "pt-BR"));
  const h = new Date(), hoje = isoDe(Date.UTC(h.getFullYear(), h.getMonth(), h.getDate())), inicioMes = isoDe(Date.UTC(h.getFullYear(), h.getMonth(), 1));
  const f = estado.filtroRel || (estado.filtroRel = { tipo: "periodo", de: inicioMes, ate: hoje, serie: "", cliente: "", marcadas: null, detalhes: true, valores: false });
  if (!f.de) { f.de = inicioMes; f.ate = hoje; }
  const campo = () => f.tipo === "equipamento" ? "serie" : "cliente";
  const opcoes = () => f.tipo === "equipamento" ? frotas : clientes;
  // Só conta como escolhido quando o texto bate com uma frota/cliente que existe
  const achado = () => opcoes().find((x) => normalizar(x.valor) === normalizar(f[campo()]));
  const doAlvo = () => { const a = achado(); if (!a) return [];
    return ordens.filter((o) => normalizar(f.tipo === "equipamento" ? o.serie : o.cliente) === normalizar(a.valor)).sort((x, y) => y.data - x.data || y.numero - x.numero); };
  const escolhidas = () => {
    if (f.tipo === "periodo") {
      if (!f.de || !f.ate) return { lista: [], p: { texto: "—" }, erro: "Escolha a data inicial e a final." };
      if (f.de > f.ate) return { lista: [], p: { texto: "—" }, erro: "A data inicial é depois da final." };
      const ini = diaUtc(f.de), fim = diaUtc(f.ate) + 864e5;
      return { lista: ordens.filter((o) => o.data >= ini && o.data < fim).sort((x, y) => x.data - y.data || x.numero - y.numero), p: { texto: f.de === f.ate ? data(ini) : `${data(ini)} a ${data(diaUtc(f.ate))}` } };
    }
    const l = doAlvo().filter((o) => !f.marcadas || f.marcadas.has(o.numero)).sort((x, y) => x.data - y.data || x.numero - y.numero);
    return { lista: l, p: { texto: l.length ? (data(l[0].data) === data(l[l.length - 1].data) ? data(l[0].data) : `${data(l[0].data)} a ${data(l[l.length - 1].data)}`) : "—" } };
  };
  const estilo = 'style="padding:10px;border:1.5px solid #C7CCD6;border-radius:10px;font-size:15px"';
  $("#conteudo").innerHTML = msgHtml() + `<h1>Relatórios</h1><p class="sub">Escolha o tipo, depois o que entra, e gere o PDF ou a planilha.</p>
    <div class="cartao"><b>1. Tipo de relatório</b><div style="display:flex;gap:8px;flex-wrap:wrap;margin-top:10px">
      ${[["periodo", "Por período"], ["equipamento", "Por frota / equipamento"], ["cliente", "Por cliente"]].map(([v, r]) => `<button class="btn ${f.tipo === v ? "" : "linha2"}" data-tipo="${v}">${r}</button>`).join("")}</div></div>
    <div class="cartao"><b>2. ${f.tipo === "periodo" ? "Período" : f.tipo === "equipamento" ? "Frota / equipamento" : "Cliente"}</b><div style="margin-top:10px">
      ${f.tipo === "periodo" ? `<div style="display:flex;gap:12px;flex-wrap:wrap;align-items:end"><label class="campo" style="margin:0">De<input id="de" type="date" value="${esc(f.de)}" ${estilo}></label>
          <label class="campo" style="margin:0">Até<input id="ate" type="date" value="${esc(f.ate)}" ${estilo}></label></div>
          <p class="muted" style="margin-top:8px">Entram todas as OS que deram entrada nesse intervalo.</p>`
        : `<input id="alvo" autocomplete="off" value="${esc(f[campo()])}" placeholder="${f.tipo === "equipamento" ? "Digite a frota ou o nº de série" : "Digite o nome do cliente"}" ${estilo.replace('style="', 'style="width:100%;')}>
          <div id="sug"></div><div id="lista"></div>`}</div></div>
    <div class="cartao"><b>3. Gerar</b><div class="muted" style="margin:8px 0" id="previa"></div>
      <label style="display:block;margin-bottom:6px"><input type="checkbox" id="det" ${f.detalhes ? "checked" : ""}> PDF com o detalhe de cada OS (problema, serviço, peças e quem fez)</label>
      ${valores ? `<label style="display:block;margin-bottom:10px"><input type="checkbox" id="val" ${f.valores ? "checked" : ""}> Incluir valores (cobrança e pagamentos)</label>` : ""}
      <div id="erroRel" class="msg erro" style="display:none"></div>
      <button class="btn" id="pdf">Gerar PDF</button> <button class="btn linha2" id="xlsx">Exportar Excel (.xlsx)</button>
      <p class="muted" style="margin-top:8px">No PDF, escolha "Salvar como PDF" no destino da impressão (no celular: Compartilhar › Imprimir › Salvar como PDF).</p></div>`;

  const prev = () => { const r = escolhidas();
    $("#previa").innerHTML = r.erro ? esc(r.erro) : `<b>${pl(r.lista.length, "OS no relatório", "OS no relatório")}</b>` + (r.lista.length ? ` · ${pl(new Set(r.lista.map((o) => normalizar(o.serie))).size, "equipamento", "equipamentos")} · ${pl(new Set(r.lista.map((o) => normalizar(o.cliente))).size, "cliente", "clientes")}` : ""); };
  // Sugestões enquanto digita (toque para completar) e, achado o alvo, as OS dele para marcar
  const pintarAlvo = () => {
    const t = normalizar(f[campo()]), a = achado();
    $("#sug").innerHTML = !t || a ? "" : (() => { const l = opcoes().filter((x) => normalizar(x.rotulo).includes(t)).slice(0, 8);
      return l.length ? `<div style="border:1px solid var(--linha);border-radius:10px;margin-top:6px;overflow:hidden">${l.map((x) => `<div class="linha clicavel" data-sug="${esc(x.valor)}" style="cursor:pointer;padding:10px 12px;margin:0">${esc(x.rotulo)}</div>`).join("")}</div>`
        : `<p class="muted" style="margin-top:8px">Nenhum${f.tipo === "cliente" ? " cliente" : "a frota"} encontrad${f.tipo === "cliente" ? "o" : "a"} com esse nome.</p>`; })();
    document.querySelectorAll("[data-sug]").forEach((d) => d.onclick = () => { f[campo()] = d.dataset.sug; $("#alvo").value = d.dataset.sug; f.marcadas = null; pintarAlvo(); });
    const alvo = doAlvo();
    if (alvo.length && !f.marcadas) f.marcadas = new Set(alvo.map((o) => o.numero));
    $("#lista").innerHTML = !alvo.length ? "" : `<div style="margin-top:14px"><label class="linha" style="cursor:pointer;font-weight:700"><input type="checkbox" id="todas" ${f.marcadas.size === alvo.length ? "checked" : ""}> Todas as OS (${alvo.length})</label>
      ${alvo.map((o) => `<label class="linha" style="cursor:pointer;gap:12px"><input type="checkbox" data-n="${Number(o.numero)}" ${f.marcadas.has(o.numero) ? "checked" : ""}>
        <div class="cresce"><b style="font-size:16px">${data(o.data)}</b> · OS nº ${os4(o.numero)}<div class="muted">${esc(f.tipo === "cliente" ? `${o.aeronave} · ${o.serie}` : o.cliente)} · ${esc(o.categoria || o.tipo || "")}${o.problema ? " — " + esc(o.problema.slice(0, 80)) : ""}</div></div>${selo(o.status)}</label>`).join("")}</div>`;
    if ($("#todas")) $("#todas").onchange = () => { f.marcadas = $("#todas").checked ? new Set(alvo.map((o) => o.numero)) : new Set(); pintarAlvo(); };
    document.querySelectorAll("[data-n]").forEach((c) => c.onchange = () => { const n = Number(c.dataset.n); c.checked ? f.marcadas.add(n) : f.marcadas.delete(n);
      $("#todas").checked = f.marcadas.size === alvo.length; prev(); });
    prev();
  };
  document.querySelectorAll("[data-tipo]").forEach((b) => b.onclick = () => { f.tipo = b.dataset.tipo; f.marcadas = null; relatorios(); });
  if ($("#de")) { $("#de").onchange = () => { f.de = $("#de").value; prev(); }; $("#ate").onchange = () => { f.ate = $("#ate").value; prev(); }; prev(); }
  if ($("#alvo")) { $("#alvo").oninput = () => { f[campo()] = $("#alvo").value; f.marcadas = null; pintarAlvo(); }; pintarAlvo(); }
  $("#det").onchange = () => { f.detalhes = $("#det").checked; };
  if ($("#val")) $("#val").onchange = () => { f.valores = $("#val").checked; };
  const preparar = () => {
    $("#erroRel").style.display = "none";
    if (f.tipo !== "periodo" && !achado()) throw new Error(f.tipo === "equipamento" ? "Digite e escolha a frota / equipamento." : "Digite e escolha o cliente.");
    const r = escolhidas();
    if (r.erro) throw new Error(r.erro);
    if (!r.lista.length) throw new Error(f.tipo === "periodo" ? "Nenhuma OS nesse período." : "Marque pelo menos uma OS.");
    return { ...r, filtros: f.tipo === "periodo" ? `Período: ${r.p.texto}` : `${pl(r.lista.length, "OS escolhida", "OS escolhidas")} · ${r.p.texto}` };
  };
  const falhar = (e) => { $("#erroRel").style.display = "block"; $("#erroRel").textContent = e.message; };
  $("#pdf").onclick = () => { try { const r = preparar(); const fr = { ...f, serie: achado()?.valor || f.serie, cliente: achado()?.valor || f.cliente };
    imprimirRelatorio(fr, r, valores && f.valores);
    auditarAqui(`Gerou relatório em PDF (${({ periodo: "período", equipamento: "frota " + fr.serie, cliente: "cliente " + fr.cliente })[f.tipo]}, ${r.p.texto})`).catch(() => {}); } catch (e) { falhar(e); } };
  $("#xlsx").onclick = () => { try { const r = preparar(); baixarExcel(r.lista, { texto: f.tipo === "periodo" ? r.p.texto : achado().valor }, valores);
    auditarAqui(`Exportou planilha Excel (${pl(r.lista.length, "OS", "OS")}, ${r.p.texto})`).catch(() => {}); } catch (e) { falhar(e); } };
}

// ---------- PDF: monta a página de impressão e abre "Salvar como PDF" ----------
function imprimirRelatorio(f, { lista, p, filtros }, comValores) {
  const kpi = (n, r) => `<div><b>${n}</b><span>${r}</span></div>`;
  const tabela = (cab, linhas) => linhas.length ? `<table><tr>${cab.map((c) => `<th>${c}</th>`).join("")}</tr>${linhas.map((l) => `<tr>${l.map((c) => `<td>${c}</td>`).join("")}</tr>`).join("")}</table>` : '<p class="muted">—</p>';
  const ranking = (pares, rot, max = 10) => tabela([rot, "Vezes"], pares.slice(0, max).map(([k, n]) => [esc(k), n]));
  const pecasRank = () => { const m = new Map(); lista.forEach((o) => pecasDe(o).forEach((x) => { const k = x.nome.trim(); m.set(k, (m.get(k) || 0) + Number(x.quantidade || 1)); }));
    return [...m].sort((a, b) => b[1] - a[1]); };
  const minutos = lista.reduce((t, o) => t + (o.finalizacao?.minutos || 0), 0);
  const retornos = lista.filter((o) => o.retorno).length;
  const quemFez = (o) => o.finalizacao ? `${esc(o.finalizacao.tecnicoNome)}` : "—";
  const total = (o) => o.cobranca ? contas(o.cobranca) : null;
  const somaValores = () => { const c = lista.map(total).filter(Boolean); return { total: c.reduce((t, x) => t + x.total, 0), pago: c.reduce((t, x) => t + x.pago, 0), saldo: c.reduce((t, x) => t + x.saldo, 0) }; };
  const detalheOs = (o) => {
    const fz = o.finalizacao, en = o.entrega, v = comValores && total(o);
    return `<div class="rel-os"><div class="t"><span>OS nº ${os4(o.numero)}</span><span>${data(o.data)}</span><span>${esc((STATUS[o.status] || [o.status])[0])}</span></div>
      <div class="kv"><div>Cliente</div><div>${esc(o.cliente)}</div><div>Equipamento</div><div>${esc(o.aeronave)} · ${esc(o.serie)}</div>
        <div>Manutenção</div><div>${o.tipo === "Corretiva" ? "Corretiva" : "Preventiva"}${o.categoria ? " · " + esc(o.categoria) : ""}${o.retorno ? " · <b>retorno</b>" : ""}</div>
        ${o.problema ? `<div>Problema</div><div>${esc(o.problema)}</div>` : ""}
        <div>Recebido por</div><div>${esc(o.tecnicoNome)} · ${esc(o.unidadeNome)}</div>
        ${fz ? `<div>Serviço executado</div><div>${esc(fz.servico)}</div><div>Quem arrumou</div><div>${esc(fz.tecnicoNome)} em ${dataHora(fz.assinadaEm)} · ${horasTxt(fz.minutos || 0)} de mão de obra</div>` : ""}
        <div>Peças</div><div>${pecasDe(o).map((x) => `${Number(x.quantidade)}× ${esc(x.nome)}`).join(", ") || "Nenhuma"}</div>
        ${en ? `<div>Entregue</div><div>${dataHora(en.em)} · retirado por ${esc(en.retiradoPor)}</div>` : ""}
        ${v ? `<div>Valores</div><div>Total ${reais(v.total)} · pago ${reais(v.pago)}${v.saldo > 0.005 ? " · saldo " + reais(v.saldo) : ""}</div>` : ""}</div></div>`;
  };
  let titulo, corpo;
  if (f.tipo === "equipamento") {
    const o0 = lista[lista.length - 1];
    titulo = `Histórico do equipamento ${o0.serie}`;
    corpo = `<div class="rel-filtros"><b>${esc(o0.aeronave)}</b> · Frota/SN <b>${esc(o0.serie)}</b> · Cliente: ${esc(o0.cliente)}</div>
      <div class="rel-kpis">${kpi(lista.length, "vezes na oficina")}${kpi(retornos, "retornos")}${kpi(horasDe(minutos) + " h", "de mão de obra")}${kpi(data(lista[0].data), "primeira entrada")}</div>
      <h2>Linha do tempo</h2>${tabela(["OS", "Entrada", "O que tinha", "O que foi feito", "Quem arrumou", "Situação"], lista.map((o) => [os4(o.numero), data(o.data),
        esc(o.categoria || o.tipo) + (o.problema ? `<br><span style="color:#666">${esc(o.problema)}</span>` : ""), esc(o.finalizacao?.servico || "—"), quemFez(o), esc((STATUS[o.status] || [o.status])[0])]))}
      <div class="dois" style="gap:16px"><div><h2>Quem trabalhou</h2>${ranking(contar(lista, (o) => o.finalizacao?.tecnicoNome), "Técnico")}</div><div><h2>Peças trocadas</h2>${ranking(pecasRank(), "Peça")}</div></div>`;
  } else if (f.tipo === "cliente") {
    titulo = `Histórico do cliente ${lista[0].cliente}`;
    const porEquip = [...new Map(lista.map((o) => [normalizar(o.serie), lista.filter((x) => normalizar(x.serie) === normalizar(o.serie))])).values()];
    corpo = `<div class="rel-kpis">${kpi(lista.length, "OS escolhidas")}${kpi(porEquip.length, "equipamentos")}${kpi(lista.filter((o) => o.status !== "Entregue").length, "em aberto")}${kpi(retornos, "retornos")}</div>
      <h2>Equipamentos</h2>${tabela(["Equipamento", "Frota / SN", "Vezes", "Última entrada", "Quem mais arrumou"], porEquip.map((l) => [esc(l[0].aeronave), esc(l[0].serie), l.length,
        data(l[l.length - 1].data), esc((contar(l, (o) => o.finalizacao?.tecnicoNome)[0] || ["—"])[0])]))}
      <h2>O que mais precisou</h2>${ranking(contar(lista, (o) => o.categoria || o.tipo), "Categoria")}`;
  } else {
    titulo = `Resumo de ${p.texto}`.replace("Resumo de ", p.texto.includes(" a ") ? "Resumo de " : "Resumo do dia ");
    corpo = `<div class="rel-kpis">${kpi(lista.length, "OS registradas")}${kpi(new Set(lista.map((o) => normalizar(o.serie))).size, "equipamentos")}${kpi(new Set(lista.map((o) => normalizar(o.cliente))).size, "clientes")}${kpi(lista.filter((o) => o.status === "Entregue").length, "entregues")}
        ${kpi(lista.filter((o) => o.status !== "Entregue").length, "em aberto")}${kpi(retornos, "retornos")}${kpi(horasDe(minutos) + " h", "de mão de obra")}${kpi(lista.filter((o) => o.tipo === "Preventiva").length, "preventivas")}</div>
      <div class="dois" style="gap:16px"><div><h2>O que mais quebrou</h2>${ranking(contar(lista, (o) => o.categoria), "Categoria")}</div><div><h2>Quem arrumou</h2>${ranking(contar(lista, (o) => o.finalizacao?.tecnicoNome), "Técnico")}</div>
        <div><h2>Equipamentos que mais vieram</h2>${ranking(contar(lista, (o) => `${o.aeronave} · ${o.serie}`), "Equipamento")}</div><div><h2>Peças mais usadas</h2>${ranking(pecasRank(), "Peça")}</div>
        <div><h2>Clientes que mais vieram</h2>${ranking(contar(lista, (o) => o.cliente), "Cliente")}</div><div><h2>Por unidade</h2>${ranking(contar(lista, (o) => o.unidadeNome), "Unidade")}</div></div>
      ${f.detalhes ? "" : `<h2>Ordens de serviço</h2>${tabela(["OS", "Entrada", "Cliente", "Equipamento", "Frota / SN", "Quem arrumou", "Situação"], lista.map((o) => [os4(o.numero), data(o.data), esc(o.cliente), esc(o.aeronave), esc(o.serie), quemFez(o), esc(grupoStatus(o))]))}`}`;
  }
  if (comValores) { const s = somaValores(); corpo += `<h2>Valores</h2><div class="rel-kpis">${kpi(reais(s.total), "cobrado")}${kpi(reais(s.pago), "recebido")}${kpi(reais(s.saldo), "a receber")}${kpi(lista.filter((o) => o.cobranca).length, "OS cobradas")}</div>`; }
  if (f.detalhes) corpo += `<h2>Detalhe de cada OS</h2>${lista.map(detalheOs).join("")}`;
  const div = document.createElement("div"); div.id = "impressao"; div.className = "m-classico";
  div.innerHTML = `<table class="rel-folha"><thead><tr><td><div class="rel-espaco"></div></td></tr></thead><tfoot><tr><td><div class="rel-espaco"></div></td></tr></tfoot><tbody><tr><td><div class="rel-cab"><img src="../logo.png" alt=""><div><h1>${esc(titulo)}</h1><div style="color:#555">${esc(estado.empresa.nome)}</div></div>
      <div class="dir">Gerado em ${dataHora(Date.now())}<br>por ${esc(estado.eu.nome)}</div></div>
    <div class="rel-filtros">${esc(filtros)}</div>${corpo}
    <div class="rel-rod">SYNCRONAG · relatório gerado pelo painel · ${pl(lista.length, "ordem de serviço", "ordens de serviço")}</div></td></tr></tbody></table>`;
  document.getElementById("impressao")?.remove(); document.body.append(div);
  const tituloAntes = document.title; document.title = "Relatorio - " + titulo.replace(/[\\/:*?"<>|]/g, "-");
  const fim = () => { div.remove(); document.title = tituloAntes; window.removeEventListener("afterprint", fim); };
  window.addEventListener("afterprint", fim);
  setTimeout(() => window.print(), 300); // espera a logo carregar
}

// ---------- Excel: .xlsx de verdade, montado aqui mesmo (sem biblioteca externa) ----------
function baixarExcel(lista, p, comValores) {
  const D = (ms) => ms ? { data: ms } : "";
  const local = (ms) => { if (!ms) return ""; const d = new Date(ms); return { data: Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()) }; };
  const cab = ["Nº OS", "Data de entrada", "Situação", "Etapa", "Cliente", "Telefone", "Equipamento", "Frota / SN", "Unidade", "Tipo", "Categoria", "Problema", "Peças",
    "Recebido por", "Serviço executado", "Mão de obra (h)", "Quem arrumou", "Finalizado em", "Retirado por", "Entregue em", "Retorno",
    ...(comValores ? ["Total (R$)", "Pago (R$)", "Saldo (R$)"] : [])];
  const linhas = lista.map((o) => { const fz = o.finalizacao, en = o.entrega, v = o.cobranca && contas(o.cobranca);
    return [o.numero, D(o.data), grupoStatus(o), (STATUS[o.status] || [o.status])[0], o.cliente, o.telefone || "", o.aeronave, o.serie, o.unidadeNome, o.tipo || "", o.categoria || "", o.problema || "",
      pecasDe(o).map((x) => `${x.quantidade}× ${x.nome}`).join("; "), o.tecnicoNome, fz?.servico || "", fz ? horasDe(fz.minutos) : "", fz?.tecnicoNome || "", local(fz?.assinadaEm),
      en?.retiradoPor || "", local(en?.em), o.retorno ? "Sim" : "Não", ...(comValores ? (v ? [v.total, v.pago, v.saldo] : ["", "", ""]) : [])]; });
  const pecas = lista.flatMap((o) => pecasDe(o).map((x) => [o.numero, D(o.data), o.cliente, o.aeronave, o.serie, x.nome, Number(x.quantidade), o.finalizacao?.tecnicoNome || o.tecnicoNome]));
  const arq = xlsx([
    { nome: "Ordens de serviço", cab, linhas, larguras: [8, 12, 12, 20, 24, 15, 22, 14, 14, 11, 18, 40, 36, 18, 40, 10, 18, 12, 18, 12, 8, 11, 11, 11] },
    { nome: "Peças", cab: ["Nº OS", "Data de entrada", "Cliente", "Equipamento", "Frota / SN", "Peça", "Quantidade", "Técnico"], linhas: pecas, larguras: [8, 12, 24, 22, 14, 30, 10, 18] },
  ]);
  const a = document.createElement("a"); a.href = URL.createObjectURL(arq);
  a.download = `SYNCRONAG - OS - ${p.texto.replace(/[\\/:*?"<>|]/g, "-")}.xlsx`; document.body.append(a); a.click();
  setTimeout(() => { URL.revokeObjectURL(a.href); a.remove(); }, 2000);
}

function xlsx(abas) {
  const x = (t) => String(t).replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F]/g, "").replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");
  const col = (i) => { let s = ""; for (i++; i; i = Math.floor((i - 1) / 26)) s = String.fromCharCode(65 + ((i - 1) % 26)) + s; return s; };
  const celula = (v, ref, estilo) => v === "" || v == null ? "" : typeof v === "number" ? `<c r="${ref}"${estilo ? ` s="${estilo}"` : ""}><v>${v}</v></c>`
    : v.data ? `<c r="${ref}" s="2"><v>${v.data / 864e5 + 25569}</v></c>` : `<c r="${ref}" t="inlineStr"${estilo ? ` s="${estilo}"` : ""}><is><t xml:space="preserve">${x(v)}</t></is></c>`;
  const folha = (a) => `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
    <sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>
    <cols>${a.larguras.map((w, i) => `<col min="${i + 1}" max="${i + 1}" width="${w}" customWidth="1"/>`).join("")}</cols><sheetData>
    <row r="1">${a.cab.map((c, i) => celula(c, col(i) + 1, 1)).join("")}</row>
    ${a.linhas.map((l, r) => `<row r="${r + 2}">${l.map((v, i) => celula(v, col(i) + (r + 2))).join("")}</row>`).join("")}</sheetData>
    ${a.linhas.length ? `<autoFilter ref="A1:${col(a.cab.length - 1)}${a.linhas.length + 1}"/>` : ""}</worksheet>`;
  const arquivos = {
    "[Content_Types].xml": `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>${abas.map((_, i) => `<Override PartName="/xl/worksheets/sheet${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>`).join("")}</Types>`,
    "_rels/.rels": `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>`,
    "xl/workbook.xml": `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>${abas.map((a, i) => `<sheet name="${x(a.nome)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>`).join("")}</sheets>${abas.map((a, i) => a.linhas.length ? `<definedNames><definedName name="_xlnm._FilterDatabase" localSheetId="${i}" hidden="1">'${x(a.nome)}'!$A$1:$${col(a.cab.length - 1)}$${a.linhas.length + 1}</definedName></definedNames>` : "").join("").replace(/<\/definedNames><definedNames>/g, "")}</workbook>`,
    "xl/_rels/workbook.xml.rels": `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${abas.map((_, i) => `<Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${i + 1}.xml"/>`).join("")}<Relationship Id="rId${abas.length + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>`,
    "xl/styles.xml": `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font></fonts><fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FF1877F2"/></patternFill></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="3"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/><xf numFmtId="14" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>`,
  };
  abas.forEach((a, i) => { arquivos[`xl/worksheets/sheet${i + 1}.xml`] = folha(a); });
  return new Blob([zipSemCompressao(arquivos)], { type: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" });
}

function zipSemCompressao(arquivos) {
  const tab = zipSemCompressao.tab || (zipSemCompressao.tab = Array.from({ length: 256 }, (_, n) => { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xEDB88320 ^ (c >>> 1) : c >>> 1; return c >>> 0; }));
  const crc = (b) => { let c = 0xFFFFFFFF; for (const x of b) c = tab[(c ^ x) & 0xFF] ^ (c >>> 8); return (c ^ 0xFFFFFFFF) >>> 0; };
  const enc = new TextEncoder(), partes = [], central = []; let pos = 0;
  const cab = (n) => { const b = new DataView(new ArrayBuffer(n)); return b; };
  for (const [nome, texto] of Object.entries(arquivos)) {
    const n = enc.encode(nome), d = enc.encode(texto), c = crc(d);
    const l = cab(30); l.setUint32(0, 0x04034b50, true); l.setUint16(4, 20, true); l.setUint16(6, 0x0800, true); l.setUint32(14, c, true);
    l.setUint32(18, d.length, true); l.setUint32(22, d.length, true); l.setUint16(26, n.length, true);
    const g = cab(46); g.setUint32(0, 0x02014b50, true); g.setUint16(4, 20, true); g.setUint16(6, 20, true); g.setUint16(8, 0x0800, true); g.setUint32(16, c, true);
    g.setUint32(20, d.length, true); g.setUint32(24, d.length, true); g.setUint16(28, n.length, true); g.setUint32(42, pos, true);
    partes.push(l, n, d); central.push(g, n); pos += 30 + n.length + d.length;
  }
  const tam = central.reduce((t, b) => t + b.byteLength, 0), fim = cab(22);
  fim.setUint32(0, 0x06054b50, true); fim.setUint16(8, Object.keys(arquivos).length, true); fim.setUint16(10, Object.keys(arquivos).length, true);
  fim.setUint32(12, tam, true); fim.setUint32(16, pos, true);
  return new Blob([...partes, ...central, fim]);
}

// ======================= Finalizar serviço =======================
async function finalizarOs(o, ativos, rg) {
  const comEstoque = ativos.has("estoque");
  const pessoas = (await ler("perfis", "ativo=eq.true&excluido=eq.false&order=nome")).filter((p) => p.papel === "TECNICO" || p.papel === "ADM");
  const itens = comEstoque ? await estoqueDaUnidade(o.unidadeId) : [];
  const preventiva = o.tipo === "Preventiva";
  let extras = [], semExtras = true;
  $("#conteudo").innerHTML = `<p class="muted"><a href="#os/${Number(o.numero)}">‹ OS nº ${os4(o.numero)}</a></p><h1>Finalizar serviço</h1><p class="sub">${esc(o.cliente)} · ${esc(o.aeronave)}</p>
    <div class="cartao"><label class="campo">O que foi feito *<textarea id="serv" rows="3"></textarea></label>
      <div class="dois"><label class="campo">Mão de obra: horas *<input id="h" type="number" min="0" value="0"></label><label class="campo">Minutos (0–59)<input id="m" type="number" min="0" max="59" value="0"></label></div>
      <label class="campo">Teste de funcionamento realizado? *<select id="teste"><option value="">Escolha…</option><option value="s">Sim</option><option value="n">Não</option></select></label>
      <label class="campo">Observação do teste *<input id="testeObs"></label></div>
    ${preventiva ? `<div class="cartao"><b>Checklist da oficina</b>${rg.checklist.map((c, i) => `<div class="linha"><div class="cresce">${esc(c)}</div>
      <label><input type="radio" name="c${i}" value="ok"> OK</label><label><input type="radio" name="c${i}" value="p"> Problema</label></div>`).join("")}</div>` : ""}
    <div class="cartao"><b>Peças adicionais</b><div id="ext"></div><button class="btn linha2" id="maisExt">+ Peça adicional</button>
      <label style="margin-left:14px"><input type="checkbox" id="semExt" checked> Nenhuma peça adicional</label></div>
    <div class="cartao"><label class="campo">Observação final * (ex.: "Sem observações")<textarea id="obs" rows="2"></textarea></label>
      <label class="campo">Mecânico responsável (assina com a senha dele) *<select id="mec">${pessoas.map((p) => `<option value="${esc(p.id)}" ${p.id === estado.eu.id ? "selected" : ""}>${esc(p.nome)}</option>`).join("")}</select></label>
      <div id="erro" class="msg erro" style="display:none"></div><button class="btn" id="fin" style="width:100%;padding:14px">Assinar e finalizar</button></div>`;
  const pintar = () => {
    $("#ext").innerHTML = semExtras ? "" : extras.map((p, i) => `<div class="linha" style="gap:8px">${comEstoque
      ? `<select data-n="${i}" style="flex:1;padding:9px;border:1.5px solid #C7CCD6;border-radius:10px"><option value="">Escolha a peça…</option>${itens.map((it) => `<option ${normalizar(it.nome) === normalizar(p.nome) ? "selected" : ""}>${esc(it.nome)}</option>`).join("")}</select>`
      : `<input data-n="${i}" value="${esc(p.nome)}" placeholder="Peça" style="flex:1;padding:9px;border:1.5px solid #C7CCD6;border-radius:10px">`}
      <input data-q="${i}" type="number" min="1" value="${p.quantidade}" style="width:80px;padding:9px;border:1.5px solid #C7CCD6;border-radius:10px"><button class="btn perigo" data-x="${i}">×</button></div>`).join("");
    document.querySelectorAll("#ext [data-n]").forEach((e) => e.oninput = e.onchange = () => { extras[e.dataset.n].nome = e.value; });
    document.querySelectorAll("#ext [data-q]").forEach((e) => e.oninput = () => { extras[e.dataset.q].quantidade = Math.max(1, parseInt(e.value) || 1); });
    document.querySelectorAll("#ext [data-x]").forEach((b) => b.onclick = () => { extras.splice(Number(b.dataset.x), 1); pintar(); });
  };
  $("#maisExt").onclick = () => { semExtras = false; $("#semExt").checked = false; extras.push({ nome: "", quantidade: 1 }); pintar(); };
  $("#semExt").onchange = (e) => { semExtras = e.target.checked; if (semExtras) extras = []; pintar(); };
  $("#fin").onclick = () => {
    const h = parseInt($("#h").value) || 0, mi = parseInt($("#m").value) || 0, total = h * 60 + mi;
    const marcados = rg.checklist.map((c, i) => [c, document.querySelector(`input[name=c${i}]:checked`)?.value]);
    const v = { serv: $("#serv").value.trim(), teste: $("#teste").value, testeObs: $("#testeObs").value.trim(), obs: $("#obs").value.trim() };
    const lista = extras.map((p) => ({ nome: p.nome.trim(), quantidade: p.quantidade }));
    let erro = !v.serv ? "Descreva o serviço executado." : total <= 0 ? "Informe o tempo de mão de obra." : mi >= 60 ? "Minutos devem ser de 0 a 59."
      : !v.teste ? "Informe se o teste de funcionamento foi realizado." : !v.testeObs ? "Escreva a observação do teste de funcionamento."
      : preventiva && marcados.some(([, x]) => !x) ? "Responda todos os itens do checklist (OK ou Problema)."
      : !semExtras && !lista.length ? 'Adicione as peças adicionais ou marque "Nenhuma peça adicional".'
      : !semExtras && lista.some((p) => !p.nome) ? "Preencha o nome de todas as peças adicionais."
      : !v.obs ? 'Escreva a observação final (ex.: "Sem observações").' : null;
    if (!erro && comEstoque) { try { conferirPecas(itens, lista); } catch (e) { erro = e.message; } }
    $("#erro").style.display = erro ? "block" : "none"; $("#erro").textContent = erro || "";
    if (erro) return;
    const mec = pessoas.find((p) => p.id === $("#mec").value);
    pedirSenha("Assinar a finalização", mec, () => acao(async () => {
      const atual = await lerOs(o.numero);
      if (atual.status === "Entregue") throw new Error("Essa OS já foi entregue.");
      if (!atual.autorizada) throw new Error("A OS ainda aguarda a aprovação do orçamento pelo cliente.");
      const fz = { servico: v.serv, minutos: total, testeVoo: v.teste === "s", testeVooObs: v.testeObs,
        checklist: preventiva ? marcados.map(([nome, x]) => ({ nome, ok: x === "ok" })) : [], pecasExtras: lista, obs: v.obs,
        tecnicoId: mec.id, tecnicoNome: mec.nome, assinadaEm: Date.now() };
      atual.status = "Pronto"; atual.finalizacao = fz;
      atual.historico = [...(atual.historico || []), evento("Pronto", "Serviço finalizado")];
      if (comEstoque) {
        // Cobrança montada como no app: preços do orçamento aprovado (ou do estoque) e o valor da hora
        const [vh] = await ler("config", "chave=eq.valor_hora");
        const aprov = atual.orcamento?.itens || [];
        const todasPecas = [...(atual.pecas || []), ...lista];
        const juntas = Object.entries(totalPorPeca(todasPecas)).map(([k, n]) => {
          const it = itens.find((i) => normalizar(i.nome) === k), a = aprov.find((x) => normalizar(x.nome) === k);
          return { nome: it?.nome || todasPecas.find((p) => normalizar(p.nome) === k).nome, qtd: n, preco: a?.preco ?? it?.preco ?? 0, custo: a?.custo ?? it?.custo ?? 0 };
        });
        const hora = atual.orcamento?.hora > 0 ? atual.orcamento.hora : Number(vh?.valor?.[atual.unidadeId] || 0);
        atual.cobranca = { itens: juntas, hora, min: total, desconto: atual.orcamento?.desconto || 0, pagamentos: [] };
      }
      await gravarOs(atual);
      if (comEstoque) await baixarPecas(itens, lista, o.numero, o.unidadeNome);
      await auditarAqui(`Finalizou o serviço (assinado por ${mec.nome}, ${h} h ${mi} min) pelo painel web`, o.numero);
      location.hash = "#os/" + o.numero;
    }, `OS nº ${os4(o.numero)} pronta para entrega.`));
  };
}

// ======================= Avisos =======================
async function avisos() {
  const lista = await ler("avisos", "order=em.desc&limit=300");
  const URG = ["decisao", "syncronag", "atraso", "retorno", "seguranca", "estoque"];
  const urg = lista.filter((a) => URG.includes(a.categoria)), dia = lista.filter((a) => !URG.includes(a.categoria));
  const bloco = (titulo, l, cor) => `<div class="cartao"><b style="color:${cor}">${titulo}</b>${l.map((a) => `<div class="linha" ${a.numero ? `style="cursor:pointer" data-os="${Number(a.numero)}"` : ""}>
    <div class="cresce"><b>${a.lido ? "" : '<span class="novo"></span>'}${esc(a.titulo)}</b><div class="muted">${esc(a.texto)}</div></div><span class="muted">${dataHora(a.em)}</span></div>`).join("") || '<p class="muted">Nada por aqui.</p>'}</div>`;
  $("#conteudo").innerHTML = msgHtml() + `<h1>Avisos</h1><p class="sub">${pl(lista.filter((a) => !a.lido).length, "aviso novo", "avisos novos")}. <button class="btn linha2" id="lidos">Marcar todos como lidos</button></p>
    ${bloco("Precisam de atenção", urg, "#C2410C")}${bloco("Dia a dia", dia, "var(--tinta)")}`;
  document.querySelectorAll("[data-os]").forEach((d) => d.onclick = () => location.hash = "#os/" + d.dataset.os);
  $("#lidos").onclick = () => acao(() => mudar("avisos", "lido=eq.false", { lido: true, notificado: true }), "Avisos marcados como lidos.");
}

// ======================= Gráficos =======================
async function graficos() {
  if (!pode("graficos")) throw new Error("Sem permissão. Fale com o suporte SYNCRONAG.");
  const [todas, unidades] = await Promise.all([ler("ordens", "order=numero").then((l) => l.map(osDe)), ler("unidades", "order=nome")]);
  let meses = 12, uni = "";
  const contar = (l, f) => Object.entries(l.reduce((m, o) => { [].concat(f(o)).filter(Boolean).forEach((k) => m[k] = (m[k] || 0) + 1); return m; }, {})).sort((a, b) => b[1] - a[1]);
  // Tabela no jeito de planilha: cabeçalho cinza, linhas de grade, nº da linha e barra de dados dentro da célula
  const tabela = (titulo, col, pares) => {
    const tot = pares.reduce((s, p) => s + p[1], 0), max = Math.max(1, ...pares.map((p) => p[1]));
    return `<div class="planilha"><div class="pl-titulo">${esc(titulo)}</div><table class="xl">
      <tr><th class="n"></th><th>${esc(col)}</th><th class="num">Qtd</th><th class="num">%</th><th class="barra-col"></th></tr>
      ${pares.length ? pares.map(([n, v], i) => `<tr><td class="n">${i + 1}</td><td>${esc(n)}</td><td class="num">${v}</td><td class="num">${tot ? ((v / tot) * 100).toFixed(1).replace(".", ",") : "0"}%</td>
        <td class="barra-col"><div class="barra" style="width:${(v / max) * 100}%"></div></td></tr>`).join("")
        + `<tr class="total"><td class="n"></td><td>Total</td><td class="num">${tot}</td><td class="num">100%</td><td class="barra-col"></td></tr>`
        : `<tr><td class="n">1</td><td colspan="4" class="vazio">Sem dados no período</td></tr>`}</table></div>`;
  };
  // Gráfico de colunas simples, como o padrão do Excel
  const colunas = (titulo, pares) => {
    const max = Math.max(1, ...pares.map((p) => p[1])), passo = Math.max(1, Math.ceil(max / 4)), topo = passo * 4;
    return `<div class="planilha"><div class="pl-titulo">${esc(titulo)}</div><div class="xl-graf">
      <div class="eixo">${[4, 3, 2, 1, 0].map((k) => `<span>${k * passo}</span>`).join("")}</div>
      <div class="area">${[0, 1, 2, 3, 4].map((k) => `<div class="grade" style="bottom:${k * 25}%"></div>`).join("")}
        ${pares.map(([n, v]) => `<div class="col"><div class="valor">${v}</div><div class="coluna" style="height:${(v / topo) * 100}%"></div><div class="rotulo">${esc(n)}</div></div>`).join("") || '<div class="vazio" style="margin:auto">Sem dados no período</div>'}</div></div></div>`;
  };
  const pintar = () => {
    const desde = meses ? Date.now() - meses * 30.4 * DIA : 0;
    const l = todas.filter((o) => o.data >= desde && (!uni || o.unidadeId === uni));
    const mesesL = [];
    for (const o of l.slice().sort((a, b) => a.data - b.data)) { const d = new Date(o.data); const k = `${String(d.getMonth() + 1).padStart(2, "0")}/${d.getFullYear()}`;
      const x = mesesL.find((m) => m[0] === k); x ? x[1]++ : mesesL.push([k, 1]); }
    const resumo = [["OS no período", l.length], ["Na oficina agora", l.filter((o) => o.status !== "Entregue").length], ["Corretivas", l.filter((o) => o.tipo === "Corretiva").length],
      ["Preventivas", l.filter((o) => o.tipo === "Preventiva").length], ["Entregues", l.filter((o) => o.status === "Entregue").length]];
    $("#gr").innerHTML = `<div class="planilha"><div class="pl-titulo">Resumo</div><table class="xl"><tr><th class="n"></th>${resumo.map(([r]) => `<th style="text-align:center">${r}</th>`).join("")}</tr>
      <tr><td class="n">1</td>${resumo.map(([, v]) => `<td class="num grande">${v}</td>`).join("")}</tr></table></div>
      ${colunas("OS por mês", mesesL)}
      <div class="dois-xl">${tabela("O que mais quebra", "Categoria", contar(l.filter((o) => o.tipo === "Corretiva"), (o) => o.categoria))}
      ${tabela("Peças mais trocadas", "Peça", contar(l, (o) => [...(o.pecas || []), ...(o.finalizacao?.pecasExtras || [])].map((p) => p.nome)).slice(0, 15))}
      ${tabela("Modelos que mais entram", "Equipamento", contar(l, (o) => o.aeronave).slice(0, 15))}
      ${tabela("Etapa das OS abertas", "Etapa", contar(l.filter((o) => o.status !== "Entregue"), (o) => (STATUS[o.status] || [o.status])[0]))}
      ${tabela("Por unidade", "Unidade", contar(l, (o) => o.unidadeNome))}
      ${tabela("Por técnico (entrada)", "Técnico", contar(l, (o) => o.tecnicoNome))}</div>`;
  };
  $("#conteudo").innerHTML = `<h1>Gráficos</h1>
    <div class="xl-filtros"><label>Período <select id="per">${[[3, "3 meses"], [6, "6 meses"], [12, "12 meses"], [0, "Tudo"]].map(([v, r]) => `<option value="${v}" ${v === meses ? "selected" : ""}>${r}</option>`).join("")}</select></label>
      <label>Unidade <select id="uns"><option value="">Todas</option>${unidades.map((u) => `<option value="${esc(u.id)}">${esc(u.nome)}</option>`).join("")}</select></label></div><div id="gr"></div>`;
  $("#per").onchange = (e) => { meses = Number(e.target.value); pintar(); };
  $("#uns").onchange = (e) => { uni = e.target.value; pintar(); };
  pintar();
}

// ======================= Plugins (pedido do ADM) =======================
// Mesmo identificador que o app gera para o pedido (UUID do tipo 3 de "empresa|plugin|em")
function md5(bytes) {
  const K = [], S = [7, 12, 17, 22, 5, 9, 14, 20, 4, 11, 16, 23, 6, 10, 15, 21];
  for (let i = 0; i < 64; i++) K[i] = Math.floor(Math.abs(Math.sin(i + 1)) * 2 ** 32) >>> 0;
  const n = bytes.length, total = ((n + 8 >> 6) + 1) * 64, m = new Uint8Array(total); m.set(bytes); m[n] = 0x80;
  const dv = new DataView(m.buffer); dv.setUint32(total - 8, (n * 8) >>> 0, true); dv.setUint32(total - 4, Math.floor(n / 2 ** 29), true);
  let a0 = 0x67452301, b0 = 0xefcdab89, c0 = 0x98badcfe, d0 = 0x10325476;
  for (let o = 0; o < total; o += 64) {
    let A = a0, B = b0, C = c0, D = d0;
    for (let i = 0; i < 64; i++) {
      let F, g; const r = i >> 4;
      if (r === 0) { F = (B & C) | (~B & D); g = i; } else if (r === 1) { F = (D & B) | (~D & C); g = (5 * i + 1) % 16; }
      else if (r === 2) { F = B ^ C ^ D; g = (3 * i + 5) % 16; } else { F = C ^ (B | ~D); g = (7 * i) % 16; }
      F = (F + A + K[i] + dv.getUint32(o + g * 4, true)) >>> 0; A = D; D = C; C = B;
      const s = S[r * 4 + (i % 4)]; B = (B + ((F << s) | (F >>> (32 - s)))) >>> 0;
    }
    a0 = (a0 + A) >>> 0; b0 = (b0 + B) >>> 0; c0 = (c0 + C) >>> 0; d0 = (d0 + D) >>> 0;
  }
  const out = new Uint8Array(16), ov = new DataView(out.buffer); [a0, b0, c0, d0].forEach((x, i) => ov.setUint32(i * 4, x, true)); return out;
}
function uuidV3(texto) {
  const h = md5(new TextEncoder().encode(texto)); h[6] = (h[6] & 0x0f) | 0x30; h[8] = (h[8] & 0x3f) | 0x80;
  const x = [...h].map((b) => b.toString(16).padStart(2, "0")).join("");
  return `${x.slice(0, 8)}-${x.slice(8, 12)}-${x.slice(12, 16)}-${x.slice(16, 20)}-${x.slice(20)}`;
}
async function meusPlugins() {
  const st = await ler("plugins");
  const status = Object.fromEntries(st.map((p) => [p.plugin, p.status]));
  $("#conteudo").innerHTML = msgHtml() + `<h1>Plugins</h1><p class="sub">Recursos extras. Peça e a SYNCRONAG libera para a sua empresa.</p>
    ${CATALOGO.map(([id, nome, desc, pronto]) => { const s = status[id];
      return `<div class="cartao ${s === "Ativo" ? "" : ""}"><div class="linha" style="border:0;padding:0"><div class="cresce"><b>${esc(nome)}</b> ${s === "Ativo" ? '<span class="selo s-trabalho">Ativo</span>' : s === "Pendente" ? '<span class="selo s-aguardando">Pedido enviado</span>' : !pronto ? '<span class="selo s-entregue">Em breve</span>' : ""}
        <div class="muted" style="margin-top:4px">${esc(desc)}</div></div>
        ${pronto && s !== "Ativo" && s !== "Pendente" && pode("plugins") ? `<button class="btn" data-p="${id}">Tenho interesse</button>` : ""}</div></div>`; }).join("")}`;
  document.querySelectorAll("[data-p]").forEach((b) => b.onclick = () => { const id = b.dataset.p, nome = CATALOGO.find((c) => c[0] === id)[1];
    acao(async () => {
      const em = Date.now(), e = estado.eu.empresa;
      const ja = st.find((p) => p.plugin === id);
      ja ? await mudar("plugins", `empresa=eq.${q(e)}&plugin=eq.${q(id)}`, { status: "Pendente" }) : await criar("plugins", { empresa: e, plugin: id, status: "Pendente" });
      await criar("pedidos_plugin", { id: uuidV3(`${e}|${id}|${em}`), empresa: e, empresa_nome: estado.empresa.nome, plugin: id, status: "Pendente", pedido_por: estado.eu.nome, em, respondido_por: "", respondido_em: 0 });
      await auditarAqui("Pediu o plugin " + nome);
    }, "Pedido enviado. A SYNCRONAG vai avaliar."); });
}

// ======================= Configurações =======================
async function config() {
  const [unidades] = await Promise.all([ler("unidades", "order=nome")]);
  $("#conteudo").innerHTML = msgHtml() + `<h1>Configurações</h1>
    <div class="cartao"><div class="kv"><div>Empresa</div><div>${esc(estado.empresa.nome)}</div><div>Seu nome</div><div>${esc(estado.eu.nome)}</div><div>Usuário</div><div>${esc(estado.eu.login)}</div></div>
      <p class="muted">Nome da empresa e o seu perfil são alterados pela SYNCRONAG.</p></div>
    ${pode("tecnicos") ? `<div class="cartao"><b>Unidades</b>${unidades.map((u) => `<div class="linha">${esc(u.nome)}</div>`).join("")}
      <div style="display:flex;gap:8px;margin-top:10px"><input id="novaUni" placeholder="Nome da nova unidade" style="flex:1;padding:10px 12px;border:1.5px solid #C7CCD6;border-radius:10px"><button class="btn" id="criarUni">Criar unidade</button></div>
      <p class="muted"><a href="#tecnicos">Técnicos ›</a></p></div>` : ""}
    ${pode("regras") ? `<div class="cartao"><b>Regras da oficina</b><p class="muted">Prazos, categorias de problema e checklist da preventiva.</p><a class="btn" href="#regras" style="text-decoration:none;display:inline-block">Abrir regras</a></div>` : ""}
    <div class="cartao"><b>Trocar minha senha</b><div class="dois" style="margin-top:10px"><label class="campo">Senha atual<input id="atual" type="password"></label><label class="campo">Nova senha (mín. 8)<input id="nova" type="password"></label></div>
      <button class="btn" id="trocar">Trocar senha</button></div>`;
  if ($("#criarUni")) $("#criarUni").onclick = () => { const n = $("#novaUni").value.trim();
    acao(async () => {
      if (n.length < 2) throw new Error("Digite o nome da unidade.");
      if (unidades.some((u) => normalizar(u.nome) === normalizar(n))) throw new Error("Já existe uma unidade com esse nome.");
      await criar("unidades", { id: crypto.randomUUID(), empresa: estado.eu.empresa, nome: n }); await auditarAqui("Criou a unidade " + n);
    }, `Unidade ${n} criada.`); };
  $("#trocar").onclick = () => acao(() => funcao("trocar_minha_senha", { atual: $("#atual").value, nova: $("#nova").value }), "Senha trocada.");
}

async function regrasTela() {
  if (!pode("regras")) throw new Error("Sem permissão. Fale com o suporte SYNCRONAG.");
  const rg = await regrasDaOficina();
  $("#conteudo").innerHTML = msgHtml() + `<p class="muted"><a href="#config">‹ Configurações</a></p><h1>Regras da oficina</h1>
    <div class="cartao"><div class="dois"><label class="campo">OS atrasada depois de (dias úteis, 1–60)<input id="atraso" type="number" value="${rg.prazoAtraso}"></label>
      <label class="campo">Conta como retorno se voltar em até (dias, 1–365)<input id="ret" type="number" value="${rg.retornoDias}"></label></div></div>
    <div class="cartao"><b>Categorias de problema</b><p class="muted">Uma por linha: <i>Categoria: o que verificar, separado, por vírgula</i></p>
      <textarea id="cats" rows="10" style="width:100%;padding:10px;border:1.5px solid #C7CCD6;border-radius:10px">${esc(Object.entries(rg.categorias).map(([k, v]) => `${k}: ${v.join(", ")}`).join("\n"))}</textarea></div>
    <div class="cartao"><b>Checklist da preventiva</b><p class="muted">Um item por linha.</p>
      <textarea id="chk" rows="8" style="width:100%;padding:10px;border:1.5px solid #C7CCD6;border-radius:10px">${esc(rg.checklist.join("\n"))}</textarea></div>
    <button class="btn" id="salvar">Salvar regras</button>`;
  $("#salvar").onclick = () => acao(async () => {
    const prazoAtraso = parseInt($("#atraso").value), retornoDias = parseInt($("#ret").value);
    if (!(prazoAtraso >= 1 && prazoAtraso <= 60)) throw new Error("O prazo de atraso precisa ser de 1 a 60 dias úteis.");
    if (!(retornoDias >= 1 && retornoDias <= 365)) throw new Error("O prazo de retorno precisa ser de 1 a 365 dias.");
    const categorias = {}, ordem = [];
    $("#cats").value.split("\n").map((l) => l.trim()).filter(Boolean).forEach((l) => { const [k, ...r] = l.split(":"); const nome = k.trim(); if (!nome) return;
      ordem.push(nome); categorias[nome] = r.join(":").split(",").map((x) => x.trim()).filter(Boolean); });
    if (!ordem.length) throw new Error("Deixe pelo menos uma categoria de problema.");
    const checklist = $("#chk").value.split("\n").map((l) => l.trim()).filter(Boolean);
    if (!checklist.length) throw new Error("Deixe pelo menos um item no checklist.");
    const valor = { prazoAtraso, retornoDias, ordem, categorias, checklist };
    rg.existe ? await mudar("config", "chave=eq.regras", { valor }) : await criar("config", { empresa: estado.eu.empresa, chave: "regras", valor });
    await auditarAqui("Alterou as regras da oficina pelo painel web");
  }, "Regras salvas. O app recebe na próxima sincronização.");
}

// ======================= Clientes e frota (plugin) =======================
function cpfValido(c) {
  const d = (c || "").replace(/\D/g, "").split("").map(Number);
  if (d.length !== 11 || d.every((x) => x === d[0])) return false;
  const dv = (n) => { const r = d.slice(0, n).reduce((s, x, i) => s + x * (n + 1 - i), 0) * 10 % 11; return r === 10 ? 0 : r; };
  return dv(9) === d[9] && dv(10) === d[10];
}
const fmtCpf = (c) => { const n = (c || "").replace(/\D/g, ""); return n.length === 11 ? `${n.slice(0, 3)}.${n.slice(3, 6)}.${n.slice(6, 9)}-${n.slice(9)}` : c; };
const digitos = (t) => (t || "").replace(/\D/g, "");
async function gravarCliente(c, novo) {
  novo ? await criar("clientes", { id: c.id, empresa: estado.eu.empresa, nome: c.nome, dados: c })
    : await mudar("clientes", "id=eq." + q(c.id), { nome: c.nome, dados: c });
}
// Igual ao app: cliente e equipamento novos da OS entram no cadastro sozinhos
async function cadastrarDaOs(o, cadastro) {
  const tel = digitos(o.telefone);
  const dono = cadastro.find((c) => (c.frota || []).some((e) => normalizar(e.serie) === normalizar(o.serie)));
  let c = dono || cadastro.find((c) => normalizar(c.nome) === normalizar(o.cliente) || (tel.length >= 10 && digitos(c.telefone) === tel));
  const novo = !c;
  if (novo) { c = { id: crypto.randomUUID(), nome: o.cliente, documento: "", telefone: o.telefone, email: "", endereco: "", obs: "", ativo: true, criadoEm: Date.now(), frota: [] };
    await auditarAqui(`Cadastrou o cliente ${c.nome} (pela OS)`); }
  let mudou = novo;
  if (!dono && o.serie && !(c.frota || []).some((e) => normalizar(e.serie) === normalizar(o.serie))) {
    c = { ...c, frota: [...(c.frota || []), { id: crypto.randomUUID(), modelo: o.aeronave, serie: o.serie, ano: "", obs: "" }] }; mudou = true;
    await auditarAqui(`Adicionou ${o.aeronave} (${o.serie}) à frota de ${c.nome} (pela OS)`);
  }
  if (mudou) await gravarCliente(c, novo);
}

async function meusClientes(id) {
  if (!(await pluginsAtivos()).has("clientes")) throw new Error("O plugin Clientes e frota não está ativo. Peça em Plugins.");
  const [linhas, ordens] = await Promise.all([ler("clientes", "order=nome"), ler("ordens", "order=numero.desc").then((l) => l.map(osDe))]);
  const todos = linhas.map(clienteDe), ativos = todos.filter((c) => c.ativo !== false);
  if (id) return fichaCliente(id === "novo" ? null : todos.find((c) => c.id === id), todos, ordens);
  const doCliente = (c) => ordens.filter((o) => normalizar(o.cliente) === normalizar(c.nome) || (c.frota || []).some((e) => normalizar(e.serie) === normalizar(o.serie)));
  $("#conteudo").innerHTML = msgHtml() + `<div style="display:flex;align-items:center"><h1 style="flex:1">Clientes e frota</h1><a class="btn" href="#meusclientes/novo" style="text-decoration:none">+ Novo cliente</a></div>
    <p class="sub">Clientes novos também entram sozinhos ao registrar uma OS.</p>
    <input id="b" placeholder="Buscar nome, CPF/CNPJ, telefone ou frota" style="width:100%;padding:8px 10px;border:1px solid #ABABAB;border-radius:2px;margin-bottom:10px">
    <div class="planilha"><div class="pl-titulo">Clientes</div><table class="xl"><tr><th class="n"></th><th>Cliente</th><th>CPF / CNPJ</th><th>Telefone</th><th class="num">Equip.</th><th class="num">OS</th><th>Última visita</th></tr><tbody id="t"></tbody></table></div>`;
  const pintar = () => {
    const b = normalizar($("#b").value), d = digitos($("#b").value);
    const l = ativos.filter((c) => !b || normalizar(c.nome).includes(b) || (d.length >= 3 && (digitos(c.documento).includes(d) || digitos(c.telefone).includes(d)))
      || (c.frota || []).some((e) => normalizar(e.serie).includes(b) || normalizar(e.modelo).includes(b)));
    $("#t").innerHTML = l.map((c, i) => { const os = doCliente(c);
      return `<tr class="clicavel" data-c="${esc(c.id)}"><td class="n">${i + 1}</td><td><b>${esc(c.nome)}</b></td><td>${esc(c.documento)}</td><td>${esc(c.telefone)}</td>
        <td class="num">${(c.frota || []).length}</td><td class="num">${os.length}</td><td>${os.length ? data(Math.max(...os.map((o) => o.data))) : "—"}</td></tr>`; }).join("")
      || '<tr><td class="n">1</td><td colspan="6" class="vazio">Nenhum cliente.</td></tr>';
    document.querySelectorAll("[data-c]").forEach((r) => r.onclick = () => location.hash = "#meusclientes/" + r.dataset.c);
  };
  $("#b").oninput = pintar; pintar();
}

function fichaCliente(c, todos, ordens) {
  const os = c ? ordens.filter((o) => normalizar(o.cliente) === normalizar(c.nome) || (c.frota || []).some((e) => normalizar(e.serie) === normalizar(o.serie))) : [];
  const gasto = os.reduce((s, o) => { const k = o.cobranca; if (!k) return s;
    const pecas = (k.itens || []).reduce((a, i) => a + i.preco * i.qtd, 0); return s + Math.max(0, pecas + (k.hora || 0) * (k.min || 0) / 60 - (k.desconto || 0)); }, 0);
  const campo = (id, r, v) => `<label class="campo">${r}<input id="${id}" value="${esc(v || "")}"></label>`;
  $("#conteudo").innerHTML = msgHtml() + `<p class="muted"><a href="#meusclientes">‹ Clientes</a></p><h1>${c ? esc(c.nome) : "Novo cliente"}</h1>
    ${c ? `<div class="planilha"><div class="pl-titulo">Resumo</div><table class="xl"><tr><th style="text-align:center">OS no histórico</th><th style="text-align:center">Última visita</th><th style="text-align:center">Equipamentos</th><th style="text-align:center">Total cobrado</th></tr>
      <tr><td class="grande">${os.length}</td><td class="grande">${os.length ? data(Math.max(...os.map((o) => o.data))) : "—"}</td><td class="grande">${(c.frota || []).length}</td><td class="grande">${gasto ? gasto.toLocaleString("pt-BR", { style: "currency", currency: "BRL" }) : "—"}</td></tr></table></div>` : ""}
    <div class="cartao"><b>Dados do cliente</b><div class="dois" style="margin-top:10px">${campo("nome", "Nome / razão social *", c?.nome)}${campo("doc", "CPF ou CNPJ", c?.documento)}
      ${campo("tel", "Telefone / WhatsApp", c?.telefone)}${campo("email", "E-mail", c?.email)}${campo("end", "Endereço / propriedade", c?.endereco)}${campo("obs", "Observações", c?.obs)}</div>
      <button class="btn" id="salvar">${c ? "Salvar dados" : "Cadastrar cliente"}</button></div>
    ${c ? `<div class="planilha"><div class="pl-titulo">Frota</div><table class="xl"><tr><th class="n"></th><th>Modelo</th><th>Frota / SN</th><th>Ano</th><th>Observação</th><th class="num">OS</th></tr>
      ${(c.frota || []).map((e, i) => `<tr><td class="n">${i + 1}</td><td>${esc(e.modelo)}</td><td>${esc(e.serie)}</td><td>${esc(e.ano)}</td><td>${esc(e.obs)}</td><td class="num">${ordens.filter((o) => normalizar(o.serie) === normalizar(e.serie)).length}</td></tr>`).join("")
        || '<tr><td class="n">1</td><td colspan="5" class="vazio">Nenhum equipamento.</td></tr>'}</table>
      <div style="display:flex;gap:8px;padding:10px;flex-wrap:wrap"><input id="eqm" placeholder="Modelo *" style="flex:2;padding:7px;border:1px solid #ABABAB;border-radius:2px"><input id="eqs" placeholder="Frota / SN *" style="flex:1;padding:7px;border:1px solid #ABABAB;border-radius:2px">
        <input id="eqa" placeholder="Ano" style="width:80px;padding:7px;border:1px solid #ABABAB;border-radius:2px"><input id="eqo" placeholder="Observação" style="flex:2;padding:7px;border:1px solid #ABABAB;border-radius:2px"><button class="btn" id="addEq">Adicionar</button></div></div>
    <div class="planilha"><div class="pl-titulo">Histórico de OS</div><table class="xl"><tr><th class="n"></th><th>Nº</th><th>Entrada</th><th>Equipamento</th><th>Frota / SN</th><th>Categoria</th><th>Status</th></tr>
      ${os.map((o, i) => `<tr class="clicavel" data-os="${Number(o.numero)}"><td class="n">${i + 1}</td><td>${os4(o.numero)}</td><td>${data(o.data)}</td><td>${esc(o.aeronave)}</td><td>${esc(o.serie)}</td><td>${esc(o.categoria)}</td><td>${selo(o.status)}</td></tr>`).join("")
        || '<tr><td class="n">1</td><td colspan="6" class="vazio">Nenhuma OS ainda.</td></tr>'}</table></div>
    ${ehAdm() ? `<button class="btn perigo" id="desativar">Desativar cliente (o histórico fica)</button>` : ""}` : ""}`;
  document.querySelectorAll("[data-os]").forEach((r) => r.onclick = () => location.hash = "#os/" + r.dataset.os);
  $("#salvar").onclick = () => acao(async () => {
    const nome = $("#nome").value.trim(), doc = digitos($("#doc").value), tel = $("#tel").value.trim();
    if (nome.length < 2) throw new Error("Digite o nome do cliente.");
    if (doc && !(doc.length === 11 && cpfValido(doc)) && !(doc.length === 14 && cnpjValido(doc))) throw new Error("CPF ou CNPJ inválido.");
    if (tel && digitos(tel).length < 10) throw new Error("Informe o telefone com DDD.");
    const outros = todos.filter((x) => x.ativo !== false && x.id !== c?.id);
    if (doc && outros.some((x) => digitos(x.documento) === doc)) throw new Error("Já existe um cliente com esse CPF/CNPJ.");
    if (outros.some((x) => normalizar(x.nome) === normalizar(nome))) throw new Error("Já existe um cliente com esse nome.");
    const novo = { ...(c || { id: crypto.randomUUID(), ativo: true, criadoEm: Date.now(), frota: [] }), nome,
      documento: doc.length === 11 ? fmtCpf(doc) : doc.length === 14 ? fmtCnpj(doc) : "", telefone: tel, email: $("#email").value.trim(), endereco: $("#end").value.trim(), obs: $("#obs").value.trim() };
    await gravarCliente(novo, !c);
    await auditarAqui((c ? "Alterou os dados do cliente " : "Cadastrou o cliente ") + nome);
    location.hash = "#meusclientes/" + novo.id;
  }, c ? "Dados salvos." : "Cliente cadastrado.");
  if (!c) return;
  $("#addEq").onclick = () => acao(async () => {
    const modelo = $("#eqm").value.trim(), serie = $("#eqs").value.trim();
    if (!modelo) throw new Error("Informe o modelo do equipamento.");
    if (!serie) throw new Error("Informe a frota / nº de série.");
    const dono = todos.find((x) => x.ativo !== false && (x.frota || []).some((e) => normalizar(e.serie) === normalizar(serie)));
    if (dono) throw new Error(`A frota / nº de série ${serie} já está com ${dono.nome}.`);
    await gravarCliente({ ...c, frota: [...(c.frota || []), { id: crypto.randomUUID(), modelo, serie, ano: $("#eqa").value.trim(), obs: $("#eqo").value.trim() }] }, false);
    await auditarAqui(`Salvou o equipamento ${modelo} (${serie}) do cliente ${c.nome}`);
  }, "Equipamento adicionado.");
  if ($("#desativar")) $("#desativar").onclick = () => confirmar("Desativar cliente", `${esc(c.nome)} some da lista. O histórico de OS continua.`, "Desativar", () => acao(async () => {
    await gravarCliente({ ...c, ativo: false }, false); await auditarAqui("Desativou o cliente " + c.nome); location.hash = "#meusclientes";
  }, "Cliente desativado."));
}

async function tecnicos() {
  if (!pode("tecnicos")) throw new Error("Sem permissão. Fale com o suporte SYNCRONAG.");
  const [pessoas, unidades] = await Promise.all([ler("perfis", "excluido=eq.false&order=nome"), ler("unidades", "order=nome")]);
  $("#conteudo").innerHTML = msgHtml() + `<h1>Técnicos</h1><p class="sub">Cadastre, bloqueie ou destrave os técnicos da empresa.</p>
    <div class="cartao"><table><tr><th>Nome</th><th>Usuário</th><th>Unidade</th><th>Situação</th><th></th></tr>
    ${pessoas.filter((u) => u.papel === "TECNICO").map((u) => `<tr><td><b>${esc(u.nome)}</b></td><td>${esc(u.login)}</td><td>${esc(unidades.find((x) => x.id === u.unidade)?.nome || "")}</td>
      <td>${!u.ativo ? "Bloqueado" : u.travado ? "Travado" : "Ativo"}</td><td style="white-space:nowrap">${u.travado ? `<button class="btn linha2" data-dest="${esc(u.id)}">Destravar</button>` : ""}<button class="btn linha2" data-senha="${esc(u.id)}">Nova senha</button><button class="btn ${u.ativo ? "perigo" : "linha2"}" data-bloq="${esc(u.id)}">${u.ativo ? "Bloquear" : "Liberar"}</button></td></tr>`).join("")}</table></div>
    <div class="cartao"><b>Cadastrar técnico</b><div class="dois" style="margin-top:10px"><label class="campo">Nome completo<input id="nome"></label><label class="campo">Usuário (login)<input id="login"></label>
      <label class="campo">Senha (mín. 8)<input id="senha" type="password"></label><label class="campo">Unidade<select id="uni">${unidades.map((u) => `<option value="${esc(u.id)}">${esc(u.nome)}</option>`).join("")}</select></label></div>
      <button class="btn" id="cad">Cadastrar</button></div>`;
  const eu = estado.eu;
  $("#cad").onclick = () => { const v = { nome: $("#nome").value, login: $("#login").value, senha: $("#senha").value, unidade: $("#uni").value };
    acao(() => funcao("criar_usuario", v), `${v.nome.trim()} cadastrado. Usuário: ${normalizar(v.login)}`); };
  document.querySelectorAll("[data-dest]").forEach((b) => b.onclick = () => { const u = pessoas.find((x) => x.id === b.dataset.dest);
    acao(async () => { await mudar("perfis", "id=eq." + q(u.id), { falhas: 0, espera_ate: 0, travado: false }); await auditar(eu.empresa, "Destravou a senha de " + u.nome); }, `${u.nome} destravado.`); });
  document.querySelectorAll("[data-bloq]").forEach((b) => b.onclick = () => { const u = pessoas.find((x) => x.id === b.dataset.bloq);
    acao(async () => { await mudar("perfis", "id=eq." + q(u.id), { ativo: !u.ativo }); await auditar(eu.empresa, (u.ativo ? "Bloqueou o técnico " : "Desbloqueou o técnico ") + u.nome); }, u.ativo ? `${u.nome} bloqueado.` : `${u.nome} liberado.`); });
  document.querySelectorAll("[data-senha]").forEach((b) => b.onclick = () => { const u = pessoas.find((x) => x.id === b.dataset.senha);
    const m = abrirModal(`<h2>Nova senha de ${esc(u.nome)}</h2><label class="campo">Senha nova (mín. 8)<input id="s" type="password"></label><button class="btn" id="ok">Salvar</button>`);
    m.querySelector("#ok").onclick = () => { const s = m.querySelector("#s").value; m.remove(); acao(() => funcao("nova_senha", { usuario: u.id, senha: s }), `Senha de ${u.nome} trocada.`); }; });
}

async function auditoriaEmpresa() {
  if (!pode("auditoria")) throw new Error("Sem permissão. Fale com o suporte SYNCRONAG.");
  const pedidos = await ler("pedidos_selo", "order=em.desc&limit=5").catch(() => []);
  const pend = pedidos.filter((p) => p.status === "Pendente");
  $("#conteudo").innerHTML = msgHtml() + `<h1>Auditoria</h1>
    <div class="cartao"><b>Precisa da auditoria oficial?</b>
      <p class="muted">Peça à SYNCRONAG o PDF da auditoria com selo de garantia. Entramos em contato pelo WhatsApp e enviamos o documento na conversa, com o código para qualquer pessoa conferir a autenticidade.</p>
      ${pend.length ? `<div class="msg ok">${pl(pend.length, "pedido aguardando", "pedidos aguardando")} a SYNCRONAG (${pend.map((p) => dataHora(p.em)).join(", ")}). Em breve entraremos em contato.</div>` : ""}
      <div class="dois"><label class="campo">WhatsApp para contato (com DDD) *<input id="selZap" inputmode="tel" placeholder="(19) 99999-0000"></label>
        <label class="campo">Motivo ou período (opcional)<input id="selMot" maxlength="500" placeholder="Ex.: OS nº 0123, março de 2026"></label></div>
      <button class="btn" id="pedirSelo">Pedir PDF com selo</button>
      ${pedidos.some((p) => p.status === "Enviado") ? `<p class="muted" style="margin-top:8px">Último enviado: ${dataHora(pedidos.find((p) => p.status === "Enviado").atendido_em)}</p>` : ""}</div>
    <div id="aud"></div>`;
  $("#pedirSelo").onclick = () => { const zap = $("#selZap").value.replace(/\D/g, ""), motivo = $("#selMot").value.trim();
    acao(async () => {
      if (zap.length < 10) throw new Error("Informe o WhatsApp com DDD.");
      await criar("pedidos_selo", { empresa: estado.eu.empresa, whatsapp: zap, motivo });
    }, "Pedido enviado à SYNCRONAG. Vamos chamar você no WhatsApp."); };
  await listaAuditoria($("#aud"), estado.eu.empresa);
}

iniciar();
