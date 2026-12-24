// SYNCRONAG · função do servidor "admin-usuarios"
// Cria empresas e logins com a chave secreta (que fica SÓ no servidor do Supabase).
// Quem chama precisa estar logado no app; as regras de quem pode o quê estão abaixo.
import { createClient } from "npm:@supabase/supabase-js@2";

const URL = Deno.env.get("SUPABASE_URL")!;
const SECRETA = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
const admin = createClient(URL, SECRETA, { auth: { persistSession: false } });
const PUBLICA = Deno.env.get("SUPABASE_ANON_KEY")!;

// Limite de tentativas (igual ao app): 4 erros -> espera 1 min; mais 2 -> travado
const ANTES_DA_ESPERA = 4, DEPOIS_DA_ESPERA = 2, ESPERA_MS = 60_000;

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};
const resposta = (corpo: unknown, status = 200) =>
  new Response(JSON.stringify(corpo), { status, headers: { ...cors, "Content-Type": "application/json" } });
const erro = (msg: string, status = 400) => resposta({ erro: msg }, status);

// "Oficina Demo" -> "oficinademo" (igual ao app)
const normalizar = (t: string) =>
  (t ?? "").trim().toLowerCase().normalize("NFD").replace(/\p{Mn}+/gu, "").replace(/[^a-z0-9._-]/g, "");

// O login do app (empresa + usuário) usa por trás um e-mail interno ALEATÓRIO: ninguém consegue
// adivinhá-lo para tentar senhas direto no Auth do Supabase (pulando o limite de tentativas daqui).
const emailAleatorio = () => {
  const b = new Uint8Array(12); crypto.getRandomValues(b);
  return Array.from(b, (x) => x.toString(16).padStart(2, "0")).join("") + "@u.syncronag.app";
};
const SENHA_MINIMA = 8;
const ERRO_LOGIN = "Empresa, usuário ou senha incorretos.";

/** E-mail interno do login (lido no Auth pelo id do perfil). */
async function emailDoPerfil(perfil: any): Promise<string | null> {
  const { data } = await admin.auth.admin.getUserById(perfil.id);
  return data?.user?.email ?? null;
}

function validaPessoa(nome: string, login: string, senha: string) {
  if ((nome ?? "").trim().split(/\s+/).length < 2) return "Digite o nome completo (nome e sobrenome).";
  if ((login ?? "").length < 3) return "O usuário precisa ter pelo menos 3 letras (sem espaço).";
  if ((senha ?? "").length < SENHA_MINIMA) return `A senha precisa ter pelo menos ${SENHA_MINIMA} caracteres.`;
  return null;
}

/**
 * Confere a senha de [perfil]. As tentativas erradas contam em [conta]:
 * no login é a própria pessoa; na assinatura de OS é QUEM está pedindo (assim ninguém trava um colega
 * errando a senha dele de propósito). erro = null se ok.
 */
async function conferirSenha(perfil: any, senha: string, conta: any = perfil, assinatura = false, manterFalhas = false): Promise<{ erro: string | null; sessao?: any }> {
  const agora = Date.now();
  const travado = conta.papel === "ADM"
    ? "Acesso travado por excesso de tentativas. Fale com o suporte SYNCRONAG."
    : "Acesso travado por excesso de tentativas. Peça ao administrador para destravar.";
  if (perfil.travado) return { erro: assinatura ? "Esta pessoa está com o acesso travado." : travado };
  if (conta.travado) return { erro: travado };
  if (conta.espera_ate > agora) {
    return { erro: `Muitas tentativas. Aguarde ${Math.ceil((conta.espera_ate - agora) / 1000)} s e tente de novo.` };
  }
  const email = await emailDoPerfil(perfil);
  const cliente = createClient(URL, PUBLICA, { auth: { persistSession: false } });
  const { data, error } = email
    ? await cliente.auth.signInWithPassword({ email, password: senha ?? "" })
    : { data: null as any, error: new Error("sem login") };
  if (!error && data?.session) {
    // Suporte com código: as falhas só zeram depois do código certo (senão a senha certa liberaria tentativas sem fim)
    if (conta.falhas > 0 && !manterFalhas) await admin.from("perfis").update({ falhas: 0, espera_ate: 0 }).eq("id", conta.id);
    // Login antigo (e-mail previsível): troca por um aleatório na hora
    if (!assinatura && email && !email.endsWith("@u.syncronag.app")) {
      await admin.auth.admin.updateUserById(perfil.id, { email: emailAleatorio(), email_confirm: true });
    }
    return { erro: null, sessao: data.session };
  }
  const falhas = conta.falhas + 1;
  const mudar: any = { falhas };
  let msg = assinatura ? "Senha incorreta." : ERRO_LOGIN;
  // Login: 4 erros -> 1 min; mais 2 -> travado. Assinatura: 4 erros -> 1 min; 10 -> travado (quem está tentando)
  const limite = assinatura ? 10 : ANTES_DA_ESPERA + DEPOIS_DA_ESPERA;
  if (falhas >= ANTES_DA_ESPERA && falhas < limite) { mudar.espera_ate = agora + ESPERA_MS; msg += " Aguarde 1 minuto para tentar de novo."; }
  if (falhas >= limite) { mudar.travado = true; msg = travado; }
  await admin.from("perfis").update(mudar).eq("id", conta.id);
  return { erro: msg };
}

// ---------- Código no celular (só o suporte) ----------
const ESPERA_CODIGO_MS = 15 * 60_000;
const PEDE_CODIGO = "Digite o código do celular. Se o campo não aparecer, atualize o aplicativo.";

/** Celulares confirmados da conta (aplicativo autenticador). */
async function celulares(id: string) {
  const { data, error } = await admin.auth.admin.mfa.listFactors({ userId: id });
  if (error) throw error;
  return data.factors.filter((f: any) => f.status === "verified");
}
const tirarCelular = async (usuario: string, id: string) => {
  const { error } = await admin.auth.admin.mfa.deleteFactor({ id, userId: usuario });
  if (error) throw error;
};
/** Nível da sessão, de dentro do token que o getUser já conferiu. */
const nivel = (token: string) => {
  try { return JSON.parse(atob(token.split(".")[1].replace(/-/g, "+").replace(/_/g, "/"))).aal; } catch { return "aal1"; }
};
async function noAuth(token: string, caminho: string, corpo: unknown) {
  const r = await fetch(`${URL}/auth/v1${caminho}`, {
    method: "POST", headers: { apikey: PUBLICA, Authorization: `Bearer ${token}`, "Content-Type": "application/json" }, body: JSON.stringify(corpo),
  });
  return { ok: r.ok, corpo: await r.json().catch(() => ({})) };
}
/** Confere o código em um celular. Devolve a sessão nova, já com o código, ou null se estiver errado. */
async function conferirCodigo(token: string, celular: string, codigo: string) {
  for (let i = 0; i < 6; i++) {
    const c = await noAuth(token, `/factors/${celular}/challenge`, {});
    if (!c.ok) throw new Error("desafio: " + c.corpo.error_code);
    const v = await noAuth(token, `/factors/${celular}/verify`, { challenge_id: c.corpo.id, code: codigo });
    if (v.ok) return v.corpo;
    if (v.corpo.error_code === "mfa_verification_failed") return null;
    // o Auth recusa quando os dois pedidos saem de endereços diferentes: tenta de novo
    if (v.corpo.error_code !== "mfa_ip_address_mismatch") throw new Error("código: " + v.corpo.error_code);
  }
  throw new Error("código: endereços diferentes");
}

const resumo = async (v: string) => {
  const limpo = v.toUpperCase().replace(/[^A-Z0-9]/g, "");
  return [...new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(limpo)))].map((n) => n.toString(16).padStart(2, "0")).join("");
};
const LETRAS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
async function novosCodigos(usuario: string) {
  const codigos = Array.from({ length: 8 }, () => {
    const s = [...crypto.getRandomValues(new Uint32Array(10))].map((n) => LETRAS[n % LETRAS.length]).join("");
    return `${s.slice(0, 5)}-${s.slice(5)}`;
  });
  await admin.from("codigos_reserva").delete().eq("usuario", usuario);
  const { error } = await admin.from("codigos_reserva").insert(await Promise.all(codigos.map(async (c) => ({ usuario, resumo: await resumo(c) }))));
  if (error) throw error;
  return codigos;
}

/** Depois da senha certa: exige o código do celular, ou um código reserva (que desliga a exigência). */
async function segundaEtapa(perfil: any, lista: any[], sessao: any, digitado: unknown): Promise<{ erro?: string; sessao?: any }> {
  const codigo = String(digitado ?? "").replace(/[^A-Za-z0-9]/g, "");
  if (!codigo) return { erro: PEDE_CODIGO };
  if (/^\d{6}$/.test(codigo)) {
    for (const f of lista) {
      const nova = await conferirCodigo(sessao.access_token, f.id, codigo);
      if (nova) return { sessao: nova };
    }
  } else {
    const { data: usado, error } = await admin.from("codigos_reserva").delete().eq("usuario", perfil.id).eq("resumo", await resumo(codigo)).select("resumo");
    if (error) throw error;
    if (usado?.length) {
      for (const f of lista) await tirarCelular(perfil.id, f.id);
      await admin.from("codigos_reserva").delete().eq("usuario", perfil.id);
      await auditar(perfil.empresa, { nome: perfil.nome, papel: "Suporte SYNCRONAG" }, "Entrou com código reserva. Código no celular desativado");
      return { sessao };
    }
  }
  // 4 erros: espera 15 minutos a cada nova tentativa. Não trava de vez, porque ninguém destrava o suporte
  const falhas = Math.min(perfil.falhas + 1, ANTES_DA_ESPERA);
  await admin.from("perfis").update({ falhas, ...(falhas >= ANTES_DA_ESPERA ? { espera_ate: Date.now() + ESPERA_CODIGO_MS } : {}) }).eq("id", perfil.id);
  return { erro: "Código incorreto." + (falhas >= ANTES_DA_ESPERA ? " Aguarde 15 minutos para tentar de novo." : " Use o que está aparecendo agora no celular.") };
}

/** Empresa pelo código ou pelo nome (sem acento; maiúscula tanto faz). */
async function acharEmpresa(digitada: string) {
  const codigo = normalizar(digitada);
  const { data: porCodigo } = await admin.from("empresas").select("*").eq("codigo", codigo).maybeSingle();
  if (porCodigo) return porCodigo;
  const { data: todas } = await admin.from("empresas").select("*");
  return (todas ?? []).find((e: any) => normalizar(e.nome) === codigo) ?? null;
}

// ---------- Exclusão definitiva (LGPD): 30 dias depois do pedido, tudo some ----------
const PRAZO_EXCLUSAO_MS = 30 * 86_400_000;
const TABELAS_DA_EMPRESA = ["movimentos", "estoque", "ordens", "avisos", "auditoria", "config", "plugins",
  "pedidos_plugin", "clientes", "contadores", "pedidos_exclusao"];

/** Apaga todos os arquivos de uma pasta do cofre de fotos. */
async function apagarFotos(pasta: string) {
  const st = admin.storage.from("fotos");
  for (let i = 0; i < 1000; i++) {
    const { data } = await st.list(pasta, { limit: 100 });
    const nomes = (data ?? []).filter((o: any) => o.id).map((o: any) => `${pasta}/${o.name}`);
    if (!nomes.length) break;
    await st.remove(nomes);
  }
}

const dataBr = (ms: number) => new Date(ms).toLocaleDateString("pt-BR", { timeZone: "America/Sao_Paulo" });
const registrarNoSuporte = (acao: string) =>
  admin.from("auditoria").insert({ empresa: "syncronag", por_nome: "Sistema", papel: "Exclusão definitiva", acao });

/** Empresa inteira: OS, fotos, clientes, estoque, avisos, auditoria, logins, unidades e a própria empresa. */
async function excluirEmpresa(codigo: string, motivo: string) {
  if (!codigo || codigo === "syncronag") return;
  const { data: emp } = await admin.from("empresas").select("nome").eq("codigo", codigo).maybeSingle();
  const { data: pessoas } = await admin.from("perfis").select("id").eq("empresa", codigo);
  await apagarFotos(codigo);
  for (const t of TABELAS_DA_EMPRESA) await admin.from(t).delete().eq("empresa", codigo);
  for (const x of pessoas ?? []) await admin.auth.admin.deleteUser(x.id);
  await admin.from("perfis").delete().eq("empresa", codigo);
  await admin.from("unidades").delete().eq("empresa", codigo);
  await admin.from("empresas").delete().eq("codigo", codigo);
  await registrarNoSuporte(`Empresa ${emp?.nome ?? codigo} excluída definitivamente (${motivo})`);
}

/** Pedido do ADM apaga a empresa inteira; de outra pessoa, só o login e o perfil dela. */
async function executarExclusao(ped: any, motivo: string) {
  const { data: perfil } = await admin.from("perfis").select("papel").eq("id", ped.usuario).maybeSingle();
  if (perfil?.papel === "ADM") return excluirEmpresa(ped.empresa, motivo);
  await admin.auth.admin.deleteUser(ped.usuario);
  await admin.from("perfis").delete().eq("id", ped.usuario);
  await admin.from("pedidos_exclusao").delete().eq("id", ped.id);
  await registrarNoSuporte(`Conta de ${ped.nome} (${ped.empresa_nome}) excluída definitivamente (${motivo})`);
}

/** Uma vez por dia (no primeiro login do dia): pedidos com 30 dias. */
async function limpezaDiaria() {
  const hoje = dataBr(Date.now());
  const { data: marca } = await admin.from("config").select("valor").eq("empresa", "syncronag").eq("chave", "ultima_limpeza").maybeSingle();
  if (marca?.valor?.dia === hoje) return;
  await admin.from("config").upsert({ empresa: "syncronag", chave: "ultima_limpeza", valor: { dia: hoje } });
  const { data: vencidos } = await admin.from("pedidos_exclusao").select("*").eq("concluido_em", 0).lt("em", Date.now() - PRAZO_EXCLUSAO_MS);
  for (const ped of vencidos ?? []) await executarExclusao(ped, `pedido de ${dataBr(Number(ped.em))}`);
}

async function auditar(empresa: string, por: { nome: string; papel: string }, acao: string) {
  await admin.from("auditoria").insert({ empresa, por_nome: por.nome, papel: por.papel, acao });
}

const PERMISSOES = ["tecnicos", "estoque", "financeiro", "graficos", "auditoria", "regras", "planilhas", "plugins"];
/** Só as permissões conhecidas, como true/false. */
const limparPermissoes = (p: any) => Object.fromEntries(PERMISSOES.map((k) => [k, !!(p && p[k])]));
const pode = (eu: any, permissao: string) => eu.papel === "SUPORTE" || (eu.papel === "ADM" && !!eu.permissoes?.[permissao]);

async function criarLogin(empresa: string, login: string, nome: string, senha: string, papel: string, unidade: string | null, permissoes: any = {}) {
  const { data: existe } = await admin.from("perfis").select("id").eq("empresa", empresa).eq("login", login).maybeSingle();
  if (existe) return "Esse usuário já existe na empresa.";
  const { data: mesmoNome } = await admin.from("perfis").select("id").eq("empresa", empresa).ilike("nome", nome.trim()).maybeSingle();
  if (mesmoNome) return "Já existe alguém com esse nome completo.";
  const { data, error } = await admin.auth.admin.createUser({
    email: emailAleatorio(), password: senha, email_confirm: true,
    user_metadata: { empresa, login, nome: nome.trim() },
  });
  if (error || !data.user) return "Não foi possível criar o login: " + (error?.message ?? "erro desconhecido");
  const { error: e2 } = await admin.from("perfis").insert({
    id: data.user.id, empresa, login, nome: nome.trim(), papel, unidade,
    permissoes: papel === "ADM" ? limparPermissoes(permissoes) : {},
  });
  if (e2) {
    await admin.auth.admin.deleteUser(data.user.id); // não deixa login sem perfil
    return "Não foi possível criar o perfil: " + e2.message;
  }
  return null;
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  try {
    const p = await req.json();

    // ENTRAR no app (não precisa estar logado): empresa + usuário + senha, com limite de tentativas
    if (p.acao === "entrar") {
      try { await limpezaDiaria(); } catch (e) { console.error("limpeza", e); }
      const emp = await acharEmpresa(p.empresa ?? "");
      if (!emp) return erro(ERRO_LOGIN);
      const { data: perfil } = await admin.from("perfis").select("*").eq("empresa", emp.codigo).eq("login", normalizar(p.login)).maybeSingle();
      if (!perfil || perfil.excluido) return erro(ERRO_LOGIN);
      const lista = perfil.papel === "SUPORTE" ? await celulares(perfil.id) : [];
      const r = await conferirSenha(perfil, p.senha, perfil, false, lista.length > 0);
      if (r.erro) return erro(r.erro);
      if (!emp.ativa || emp.excluida) return erro("Acesso da empresa suspenso. Fale com o suporte SYNCRONAG.");
      if (!perfil.ativo) return erro("Usuário bloqueado. Fale com o administrador da empresa.");
      if (lista.length) {
        const c = await segundaEtapa(perfil, lista, r.sessao, p.codigo);
        if (c.erro) return resposta({ erro: c.erro, precisa_codigo: true }, 400);
        r.sessao = c.sessao;
        if (perfil.falhas > 0) await admin.from("perfis").update({ falhas: 0, espera_ate: 0 }).eq("id", perfil.id);
      }
      const papel = perfil.papel === "ADM" ? "Administrador" : perfil.papel === "SUPORTE" ? "Suporte SYNCRONAG" : "Técnico";
      await admin.from("auditoria").insert({ empresa: emp.codigo, por_id: perfil.id, por_nome: perfil.nome, papel, acao: "Entrou no app" });
      return resposta({ ok: true, sessao: r.sessao, perfil, empresa: emp });
    }

    // Quem está chamando (pelo token do login no app)
    const token = (req.headers.get("Authorization") ?? "").replace("Bearer ", "");
    const { data: quem } = await admin.auth.getUser(token);
    if (!quem?.user) return erro("Entre no app para fazer isso.", 401);
    const { data: eu } = await admin.from("perfis").select("*").eq("id", quem.user.id).maybeSingle();
    if (!eu || !eu.ativo || eu.excluido || eu.travado) return erro("Sem acesso.", 403);
    if (eu.papel === "SUPORTE" && nivel(token) !== "aal2" && (await celulares(eu.id)).length) return erro("Sessão encerrada. Entre de novo com o código do celular.", 401);
    const autor = { nome: eu.nome, papel: eu.papel === "SUPORTE" ? "Suporte SYNCRONAG" : eu.papel === "ADM" ? "Administrador" : "Técnico" };

    if (String(p.acao).startsWith("celular_")) {
      if (eu.papel !== "SUPORTE") return erro("O código no celular é só para o suporte SYNCRONAG.", 403);
      const lista = await celulares(eu.id);
      const este = lista.find((f: any) => f.id === p.id);
      switch (p.acao) {
        case "celular_lista":
          return resposta({ celulares: lista.map((f: any) => ({ id: f.id, nome: f.friendly_name ?? "Celular", desde: f.created_at })) });

        case "celular_iniciar": {
          const nome = String(p.nome ?? "").trim().slice(0, 40);
          if (!nome) return erro("Dê um nome para o celular.");
          if (lista.some((f: any) => f.friendly_name === nome)) return erro("Já existe um celular com este nome. Use outro.");
          // cadastro que ficou pela metade ocupa o nome
          const { data: todos } = await admin.auth.admin.mfa.listFactors({ userId: eu.id });
          for (const f of todos?.factors ?? []) if (f.status !== "verified") await tirarCelular(eu.id, f.id);
          const f = await noAuth(token, "/factors", { factor_type: "totp", friendly_name: nome, issuer: "SYNCRONAG" });
          if (!f.ok) return erro("Não foi possível cadastrar o celular. Tente de novo.");
          const segredo = f.corpo.totp.secret;
          // o e-mail interno é aleatório: no autenticador aparece o usuário
          return resposta({ id: f.corpo.id, segredo, uri: `otpauth://totp/SYNCRONAG:${encodeURIComponent(eu.login)}?secret=${segredo}&issuer=SYNCRONAG&algorithm=SHA1&digits=6&period=30` });
        }

        case "celular_confirmar": {
          const sessao = await conferirCodigo(token, String(p.id ?? ""), String(p.codigo ?? "").replace(/\D/g, ""));
          if (!sessao) return erro("Código incorreto. Use o que está aparecendo agora e confira se a hora do celular está automática.");
          const novo = (await celulares(eu.id)).find((f: any) => f.id === p.id);
          await auditar(eu.empresa, autor, `Ativou o código no celular: ${novo?.friendly_name ?? ""}`);
          return resposta({ sessao, codigos: lista.length ? null : await novosCodigos(eu.id) });
        }

        case "celular_codigos":
          if (!lista.length) return erro("Ative primeiro o código no celular.");
          await auditar(eu.empresa, autor, "Gerou novos códigos reserva");
          return resposta({ codigos: await novosCodigos(eu.id) });

        case "celular_remover":
          if (!este) return erro("Este celular já foi removido.");
          await tirarCelular(eu.id, este.id);
          if (lista.length === 1) await admin.from("codigos_reserva").delete().eq("usuario", eu.id);
          await auditar(eu.empresa, autor, `Removeu o código no celular: ${este.friendly_name ?? ""}`);
          return resposta({ ok: true });
      }
      return erro("Ação desconhecida.");
    }

    switch (p.acao) {
      // Assinatura da OS: a senha de quem assina (mesma empresa), com o mesmo limite de tentativas
      case "conferir_senha": {
        const { data: alvo } = await admin.from("perfis").select("*").eq("id", p.usuario ?? "").maybeSingle();
        if (!alvo || alvo.empresa !== eu.empresa || !alvo.ativo || alvo.excluido) return erro("Técnico não encontrado ou bloqueado.");
        const r = await conferirSenha(alvo, p.senha, eu, true);
        return r.erro ? erro(r.erro) : resposta({ ok: true });
      }

      // Qualquer pessoa troca a própria senha confirmando a atual
      case "trocar_minha_senha": {
        if ((p.nova ?? "").length < SENHA_MINIMA) return erro(`A senha precisa ter pelo menos ${SENHA_MINIMA} caracteres.`);
        if (p.nova === p.atual) return erro("A nova senha precisa ser diferente da atual.");
        const r = await conferirSenha(eu, p.atual);
        if (r.erro) return erro(r.erro.startsWith(ERRO_LOGIN) ? "Senha atual incorreta." + r.erro.slice(ERRO_LOGIN.length) : r.erro);
        const { error } = await admin.auth.admin.updateUserById(eu.id, { password: p.nova });
        if (error) return erro("Não foi possível trocar a senha: " + error.message);
        await auditar(eu.empresa, autor, "Trocou a própria senha");
        return resposta({ ok: true });
      }

      // ADM muda o usuário (login) de um técnico da empresa
      case "alterar_login": {
        const { data: alvo } = await admin.from("perfis").select("*").eq("id", p.usuario ?? "").maybeSingle();
        if (!alvo) return erro("Usuário não encontrado.");
        const autorizado = eu.papel === "SUPORTE" || (pode(eu, "tecnicos") && alvo.empresa === eu.empresa && alvo.papel === "TECNICO");
        if (!autorizado) return erro("Sem permissão.", 403);
        const login = normalizar(p.login);
        if (login.length < 3) return erro("O usuário precisa ter pelo menos 3 letras (sem espaço).");
        const { data: ja } = await admin.from("perfis").select("id").eq("empresa", alvo.empresa).eq("login", login).maybeSingle();
        if (ja && ja.id !== alvo.id) return erro("Esse usuário já existe na empresa.");
        // O e-mail interno é aleatório e não depende do usuário: muda só o perfil
        const { error } = await admin.from("perfis").update({ login }).eq("id", alvo.id);
        if (error) return erro("Não foi possível mudar o usuário.");
        await auditar(alvo.empresa, autor, `Mudou o usuário de ${alvo.nome} para ${login}`);
        return resposta({ ok: true });
      }

      // SUPORTE: nova empresa cliente + o login do ADM dela + a primeira unidade
      case "criar_empresa": {
        if (eu.papel !== "SUPORTE") return erro("Só o suporte SYNCRONAG cria empresas.", 403);
        const nomeEmpresa = (p.empresa_nome ?? "").trim();
        const codigo = normalizar(nomeEmpresa);
        if (codigo.length < 3) return erro("O nome da empresa precisa ter pelo menos 3 letras.");
        const login = normalizar(p.login);
        const v = validaPessoa(p.nome, login, p.senha);
        if (v) return erro(v);
        const { data: ja } = await admin.from("empresas").select("codigo").eq("codigo", codigo).maybeSingle();
        if (ja) return erro("Já existe uma empresa com esse nome.");
        const t = (v: any) => (v ?? "").toString().trim();
        const { error: e1 } = await admin.from("empresas").insert({
          codigo, nome: nomeEmpresa, cnpj: t(p.cnpj), responsavel: t(p.responsavel), cargo: t(p.cargo),
          telefone: t(p.telefone), email: t(p.email), observacoes: t(p.observacoes),
        });
        if (e1) return erro("Não foi possível criar a empresa: " + e1.message);
        const unidadeNome = (p.unidade_nome ?? "").trim() || "Matriz";
        await admin.from("unidades").insert({ empresa: codigo, nome: unidadeNome });
        const falha = await criarLogin(codigo, login, p.nome, p.senha, "ADM", null, p.permissoes ?? Object.fromEntries(PERMISSOES.map((k) => [k, true])));
        if (falha) return erro(falha);
        await auditar(codigo, autor, `Criou a empresa ${nomeEmpresa} e o administrador ${p.nome.trim()}`);
        await auditar("syncronag", autor, `Criou a empresa ${nomeEmpresa} (${codigo})`);
        return resposta({ ok: true, codigo });
      }

      // ADM: técnico na própria empresa · SUPORTE: técnico ou ADM em qualquer empresa
      case "criar_usuario": {
        const empresa = eu.papel === "SUPORTE" ? normalizar(p.empresa) : eu.empresa;
        const papel = eu.papel === "SUPORTE" && p.papel === "ADM" ? "ADM" : "TECNICO";
        if (!pode(eu, "tecnicos")) return erro("Sem permissão para cadastrar técnicos. Fale com o suporte SYNCRONAG.", 403);
        const login = normalizar(p.login);
        const v = validaPessoa(p.nome, login, p.senha);
        if (v) return erro(v);
        let unidade: string | null = null;
        if (papel === "TECNICO") {
          const { data: u } = await admin.from("unidades").select("id").eq("id", p.unidade ?? "").eq("empresa", empresa).maybeSingle();
          if (!u) return erro("Escolha a unidade do técnico.");
          unidade = u.id;
        }
        const falha = await criarLogin(empresa, login, p.nome, p.senha, papel, unidade, p.permissoes);
        if (falha) return erro(falha);
        await auditar(empresa, autor, `Cadastrou ${papel === "ADM" ? "o administrador" : "o técnico"} ${p.nome.trim()}`);
        return resposta({ ok: true });
      }

      // ADM troca a senha de um técnico da empresa · SUPORTE troca a de qualquer um (destrava junto)
      case "nova_senha": {
        if ((p.senha ?? "").length < SENHA_MINIMA) return erro(`A senha precisa ter pelo menos ${SENHA_MINIMA} caracteres.`);
        const { data: alvo } = await admin.from("perfis").select("*").eq("id", p.usuario ?? "").maybeSingle();
        if (!alvo) return erro("Usuário não encontrado.");
        const autorizado = eu.papel === "SUPORTE" || (pode(eu, "tecnicos") && alvo.empresa === eu.empresa && alvo.papel === "TECNICO");
        if (!autorizado) return erro("Sem permissão para trocar essa senha.", 403);
        const { error } = await admin.auth.admin.updateUserById(alvo.id, { password: p.senha });
        if (error) return erro("Não foi possível trocar a senha: " + error.message);
        await admin.from("perfis").update({ falhas: 0, espera_ate: 0, travado: false }).eq("id", alvo.id);
        await auditar(alvo.empresa, autor, `Definiu uma senha nova para ${alvo.nome}`);
        return resposta({ ok: true });
      }

      // SUPORTE conclui um pedido de exclusão: apaga login e contato; as OS ficam (auditoria)
      case "excluir_conta": {
        if (eu.papel !== "SUPORTE") return erro("Só o suporte SYNCRONAG conclui exclusões.", 403);
        const { data: ped } = await admin.from("pedidos_exclusao").select("*").eq("id", p.pedido ?? "").maybeSingle();
        if (!ped || ped.concluido_em !== 0) return erro("Pedido não encontrado ou já concluído.");
        if (p.cancelar) {
          await admin.from("pedidos_exclusao").update({ concluido_em: -1, concluido_por: eu.nome, contato: "(cancelado)" }).eq("id", ped.id);
          await auditar(ped.empresa, autor, `Cancelou o pedido de exclusão de ${ped.nome}`);
          return resposta({ ok: true });
        }
        await executarExclusao(ped, `adiantada pelo suporte ${eu.nome}`);
        return resposta({ ok: true });
      }

      default:
        return erro("Ação desconhecida.");
    }
  } catch (e) {
    console.error(e);
    return erro("Erro no servidor. Tente de novo em instantes.", 500);
  }
});
