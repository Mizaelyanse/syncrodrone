// SYNCRONAG · função do servidor "admin-usuarios"
// Cria empresas e logins com a chave secreta (que fica SÓ no servidor do Supabase).
// Quem chama precisa estar logado no app; as regras de quem pode o quê estão abaixo.
import { createClient } from "npm:@supabase/supabase-js@2";

const URL = Deno.env.get("SUPABASE_URL")!;
const SECRETA = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
const admin = createClient(URL, SECRETA, { auth: { persistSession: false } });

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

// O login do app (empresa + usuário) vira um e-mail interno, que ninguém precisa saber
const emailDe = (empresa: string, login: string) => `${login}@${empresa}.syncronag.app`;

function validaPessoa(nome: string, login: string, senha: string) {
  if ((nome ?? "").trim().split(/\s+/).length < 2) return "Digite o nome completo (nome e sobrenome).";
  if ((login ?? "").length < 3) return "O usuário precisa ter pelo menos 3 letras (sem espaço).";
  if ((senha ?? "").length < 6) return "A senha precisa ter pelo menos 6 caracteres.";
  return null;
}

async function auditar(empresa: string, por: { nome: string; papel: string }, acao: string) {
  await admin.from("auditoria").insert({ empresa, por_nome: por.nome, papel: por.papel, acao });
}

async function criarLogin(empresa: string, login: string, nome: string, senha: string, papel: string, unidade: string | null) {
  const { data: existe } = await admin.from("perfis").select("id").eq("empresa", empresa).eq("login", login).maybeSingle();
  if (existe) return "Esse usuário já existe na empresa.";
  const { data: mesmoNome } = await admin.from("perfis").select("id").eq("empresa", empresa).ilike("nome", nome.trim()).maybeSingle();
  if (mesmoNome) return "Já existe alguém com esse nome completo.";
  const { data, error } = await admin.auth.admin.createUser({
    email: emailDe(empresa, login), password: senha, email_confirm: true,
    user_metadata: { empresa, login, nome: nome.trim() },
  });
  if (error || !data.user) return "Não foi possível criar o login: " + (error?.message ?? "erro desconhecido");
  const { error: e2 } = await admin.from("perfis").insert({
    id: data.user.id, empresa, login, nome: nome.trim(), papel, unidade,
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
    // Quem está chamando (pelo token do login no app)
    const token = (req.headers.get("Authorization") ?? "").replace("Bearer ", "");
    const { data: quem } = await admin.auth.getUser(token);
    if (!quem?.user) return erro("Entre no app para fazer isso.", 401);
    const { data: eu } = await admin.from("perfis").select("*").eq("id", quem.user.id).maybeSingle();
    if (!eu || !eu.ativo || eu.excluido || eu.travado) return erro("Sem acesso.", 403);
    const autor = { nome: eu.nome, papel: eu.papel === "SUPORTE" ? "Suporte SYNCRONAG" : "Administrador" };

    const p = await req.json();
    switch (p.acao) {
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
        const { error: e1 } = await admin.from("empresas").insert({ codigo, nome: nomeEmpresa });
        if (e1) return erro("Não foi possível criar a empresa: " + e1.message);
        const unidadeNome = (p.unidade_nome ?? "").trim() || "Matriz";
        await admin.from("unidades").insert({ empresa: codigo, nome: unidadeNome });
        const falha = await criarLogin(codigo, login, p.nome, p.senha, "ADM", null);
        if (falha) return erro(falha);
        await auditar(codigo, autor, `Criou a empresa ${nomeEmpresa} e o administrador ${p.nome.trim()}`);
        await auditar("syncronag", autor, `Criou a empresa ${nomeEmpresa} (${codigo})`);
        return resposta({ ok: true, codigo });
      }

      // ADM: técnico na própria empresa · SUPORTE: técnico ou ADM em qualquer empresa
      case "criar_usuario": {
        const empresa = eu.papel === "SUPORTE" ? normalizar(p.empresa) : eu.empresa;
        const papel = eu.papel === "SUPORTE" && p.papel === "ADM" ? "ADM" : "TECNICO";
        if (eu.papel === "TECNICO") return erro("Só o administrador cadastra técnicos.", 403);
        const login = normalizar(p.login);
        const v = validaPessoa(p.nome, login, p.senha);
        if (v) return erro(v);
        let unidade: string | null = null;
        if (papel === "TECNICO") {
          const { data: u } = await admin.from("unidades").select("id").eq("id", p.unidade ?? "").eq("empresa", empresa).maybeSingle();
          if (!u) return erro("Escolha a unidade do técnico.");
          unidade = u.id;
        }
        const falha = await criarLogin(empresa, login, p.nome, p.senha, papel, unidade);
        if (falha) return erro(falha);
        await auditar(empresa, autor, `Cadastrou ${papel === "ADM" ? "o administrador" : "o técnico"} ${p.nome.trim()}`);
        return resposta({ ok: true });
      }

      // ADM troca a senha de um técnico da empresa · SUPORTE troca a de qualquer um (destrava junto)
      case "nova_senha": {
        if ((p.senha ?? "").length < 6) return erro("A senha precisa ter pelo menos 6 caracteres.");
        const { data: alvo } = await admin.from("perfis").select("*").eq("id", p.usuario ?? "").maybeSingle();
        if (!alvo) return erro("Usuário não encontrado.");
        const pode = eu.papel === "SUPORTE" || (eu.papel === "ADM" && alvo.empresa === eu.empresa && alvo.papel === "TECNICO");
        if (!pode) return erro("Sem permissão para trocar essa senha.", 403);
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
        if (!ped || ped.concluido_em > 0) return erro("Pedido não encontrado ou já concluído.");
        await admin.from("perfis").update({ excluido: true, ativo: false, login: `excluido-${ped.usuario.slice(0, 8)}` }).eq("id", ped.usuario);
        await admin.auth.admin.updateUserById(ped.usuario, { ban_duration: "876000h", email: `${ped.usuario}@excluido.syncronag.app`, user_metadata: {} });
        await admin.from("pedidos_exclusao").update({ concluido_em: Date.now(), concluido_por: eu.nome, contato: "(removido)" }).eq("id", ped.id);
        await auditar(ped.empresa, autor, `Concluiu a exclusão da conta de ${ped.nome}`);
        return resposta({ ok: true });
      }

      default:
        return erro("Ação desconhecida.");
    }
  } catch (e) {
    return erro("Erro no servidor: " + (e as Error).message, 500);
  }
});
