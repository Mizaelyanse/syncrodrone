-- SYNCRONAG · Supabase · 03 · Controle do Suporte sobre os clientes
-- * empresa com CNPJ, responsável, cargo, contatos; só o suporte altera
-- * permissões do ADM por caixinha (o banco obedece); ADM não muda o próprio perfil
-- * empresa bloqueada/excluída perde o acesso na hora
-- * suporte lê a auditoria de todos os clientes (ninguém altera nem apaga)
-- Pode rodar de novo.

alter table public.empresas add column if not exists cnpj        text not null default '';
alter table public.empresas add column if not exists responsavel text not null default '';
alter table public.empresas add column if not exists cargo       text not null default '';
alter table public.empresas add column if not exists telefone    text not null default '';
alter table public.empresas add column if not exists email       text not null default '';
alter table public.empresas add column if not exists observacoes text not null default '';
alter table public.empresas add column if not exists excluida    boolean not null default false;

alter table public.perfis add column if not exists permissoes jsonb not null default '{}'::jsonb;
-- ADMs que já existem ficam com tudo liberado
update public.perfis set permissoes =
  '{"tecnicos":true,"estoque":true,"financeiro":true,"graficos":true,"auditoria":true,"regras":true,"planilhas":true,"plugins":true}'::jsonb
  where papel = 'ADM' and permissoes = '{}'::jsonb;

-- Quem está logado só tem acesso se a empresa estiver ativa
create or replace function public.minha_empresa() returns text
language sql stable security definer set search_path = public as $$
  select p.empresa from public.perfis p join public.empresas e on e.codigo = p.empresa
  where p.id = auth.uid() and p.ativo and not p.excluido and not p.travado and e.ativa and not e.excluida
$$;

create or replace function public.meu_papel() returns text
language sql stable security definer set search_path = public as $$
  select p.papel from public.perfis p join public.empresas e on e.codigo = p.empresa
  where p.id = auth.uid() and p.ativo and not p.excluido and not p.travado and e.ativa and not e.excluida
$$;

-- Permissão do ADM (o suporte libera por caixinha)
create or replace function public.tem_permissao(p text) returns boolean
language sql stable security definer set search_path = public as $$
  select coalesce((select public.meu_papel() = 'ADM' and coalesce((permissoes ->> p)::boolean, false)
                   from public.perfis where id = auth.uid()), false)
$$;

-- Perfis: o ADM não muda o próprio perfil nem permissões de ninguém
create or replace function public.perfis_protege() returns trigger
language plpgsql as $$
begin
  if auth.uid() is null or public.sou_suporte() then return new; end if; -- servidor / suporte
  if new.empresa <> old.empresa or new.papel <> old.papel or new.id <> old.id
     or new.permissoes is distinct from old.permissoes then
    raise exception 'Alteração não permitida.';
  end if;
  if old.papel = 'ADM' then
    raise exception 'Administradores só são alterados pelo suporte SYNCRONAG.';
  end if;
  if old.id = auth.uid() then
    raise exception 'Alteração não permitida.';
  end if;
  return new;
end $$;

-- Empresa: o ADM não altera mais (nome, CNPJ etc. são do suporte)
drop policy if exists empresas_adm on public.empresas;

-- Técnicos e unidades: só ADM com a permissão
drop policy if exists perfis_alterar on public.perfis;
create policy perfis_alterar on public.perfis for update to authenticated
  using ((public.tem_permissao('tecnicos') and public.da_minha_empresa(empresa)) or public.sou_suporte())
  with check ((public.tem_permissao('tecnicos') and public.da_minha_empresa(empresa)) or public.sou_suporte());
drop policy if exists unidades_criar on public.unidades;
create policy unidades_criar on public.unidades for insert to authenticated
  with check ((public.tem_permissao('tecnicos') and public.da_minha_empresa(empresa)) or public.sou_suporte());
drop policy if exists unidades_alterar on public.unidades;
create policy unidades_alterar on public.unidades for update to authenticated
  using ((public.tem_permissao('tecnicos') and public.da_minha_empresa(empresa)) or public.sou_suporte())
  with check ((public.tem_permissao('tecnicos') and public.da_minha_empresa(empresa)) or public.sou_suporte());

-- Estoque: cadastrar peça só ADM com a permissão
drop policy if exists estoque_criar on public.estoque;
create policy estoque_criar on public.estoque for insert to authenticated
  with check (public.tem_permissao('estoque') and public.da_minha_empresa(empresa));

-- Regras da oficina e valor da hora
drop policy if exists config_criar on public.config;
create policy config_criar on public.config for insert to authenticated
  with check (public.da_minha_empresa(empresa) and (
    (chave = 'regras' and public.tem_permissao('regras')) or (chave = 'valor_hora' and public.tem_permissao('financeiro'))));
drop policy if exists config_alterar on public.config;
create policy config_alterar on public.config for update to authenticated
  using (public.da_minha_empresa(empresa) and (
    (chave = 'regras' and public.tem_permissao('regras')) or (chave = 'valor_hora' and public.tem_permissao('financeiro'))))
  with check (public.da_minha_empresa(empresa));

-- Auditoria: ADM com a permissão lê a da empresa; o suporte lê a de todos
drop policy if exists auditoria_ver on public.auditoria;
create policy auditoria_ver on public.auditoria for select to authenticated
  using ((public.tem_permissao('auditoria') and public.da_minha_empresa(empresa)) or public.sou_suporte());

-- Avisos: o suporte também notifica qualquer cliente (já podia criar); vê os da SYNCRONAG
grant execute on function public.tem_permissao(text) to authenticated;
grant all on all tables in schema public to service_role;
