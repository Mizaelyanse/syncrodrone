-- =====================================================================
-- SYNCRONAG · Supabase · 01 · Estrutura do banco e regras de acesso
-- Colar inteiro no SQL Editor do Supabase e clicar em Run. Pode rodar de novo sem estragar nada.
--
-- Regras de ouro (iguais às do app):
--  * cada empresa só enxerga os próprios dados (RLS);
--  * nada é apagado pelo app: não existe permissão de DELETE em nenhuma tabela;
--  * auditoria só aceita linhas novas, com o nome de quem está logado;
--  * técnico não altera preço/custo/mínimo do estoque, nem regras da oficina;
--  * plugins só a SYNCRONAG (suporte) libera.
-- =====================================================================

create extension if not exists pgcrypto;

-- ---------- Tabelas ----------

create table if not exists public.empresas (
  codigo     text primary key,               -- ex.: "oficinademo"
  nome       text not null,
  ativa      boolean not null default true,
  criada_em  timestamptz not null default now()
);

create table if not exists public.unidades (
  id       uuid primary key default gen_random_uuid(),
  empresa  text not null references public.empresas(codigo),
  nome     text not null,
  unique (empresa, nome)
);

-- Uma linha por pessoa (o login/senha ficam no Auth do Supabase)
create table if not exists public.perfis (
  id         uuid primary key references auth.users(id) on delete cascade,
  empresa    text not null references public.empresas(codigo),
  login      text not null,
  nome       text not null,
  papel      text not null check (papel in ('ADM', 'TECNICO', 'SUPORTE')),
  unidade    uuid references public.unidades(id),
  ativo      boolean not null default true,
  falhas     int not null default 0,
  espera_ate bigint not null default 0,
  travado    boolean not null default false,
  excluido   boolean not null default false,
  unique (empresa, login)
);

-- Ordens de serviço: colunas para busca + o documento completo (o mesmo JSON do app)
create table if not exists public.ordens (
  empresa        text not null references public.empresas(codigo),
  numero         int  not null,
  status         text not null,
  unidade        uuid,
  serie          text not null default '',
  cliente        text not null default '',
  dados          jsonb not null,
  atualizado_em  timestamptz not null default now(),
  atualizado_por uuid default auth.uid(),
  primary key (empresa, numero)
);
create index if not exists ordens_status on public.ordens (empresa, status);
create index if not exists ordens_serie  on public.ordens (empresa, serie);

-- Número da OS sem repetir, mesmo com vários celulares ao mesmo tempo
create table if not exists public.contadores (
  empresa  text primary key references public.empresas(codigo),
  ultima_os int not null default 0
);

create table if not exists public.estoque (
  id         uuid primary key default gen_random_uuid(),
  empresa    text not null references public.empresas(codigo),
  unidade    uuid not null references public.unidades(id),
  nome       text not null,
  quantidade int not null default 0 check (quantidade >= 0),
  minimo     int not null default 0,
  custo      numeric(12,2) not null default 0,
  preco      numeric(12,2) not null default 0,
  unique (unidade, nome)
);

create table if not exists public.movimentos (
  id       uuid primary key default gen_random_uuid(),
  empresa  text not null references public.empresas(codigo),
  item     uuid not null references public.estoque(id),
  nome     text not null,
  unidade  uuid not null,
  tipo     text not null,
  qtd      int not null,
  saldo    int not null,
  obs      text not null default '',
  por      text not null,
  em       bigint not null,
  os       int not null default 0
);

create table if not exists public.avisos (
  id         uuid primary key default gen_random_uuid(),
  empresa    text not null references public.empresas(codigo),
  numero     int not null default 0,
  titulo     text not null,
  texto      text not null,
  em         bigint not null,
  notificado boolean not null default false,
  lido       boolean not null default false
);

-- Auditoria: só acrescenta. Quem fez é preenchido pelo próprio banco (não dá para falsificar)
create table if not exists public.auditoria (
  id       bigint generated always as identity primary key,
  empresa  text not null references public.empresas(codigo),
  em       bigint not null default (extract(epoch from now()) * 1000)::bigint,
  por_id   uuid default auth.uid(),       -- vazio = função do servidor
  por_nome text not null default '',
  papel    text not null default '',
  acao     text not null,
  os       int not null default 0
);
create index if not exists auditoria_empresa on public.auditoria (empresa, em desc);

-- Configurações da empresa: regras da oficina, valor da hora por unidade
create table if not exists public.config (
  empresa  text not null references public.empresas(codigo),
  chave    text not null,           -- 'regras', 'valor_hora'
  valor    jsonb not null,
  primary key (empresa, chave)
);

-- Plugins por empresa (status só o suporte muda) e pedidos de interesse
create table if not exists public.plugins (
  empresa  text not null references public.empresas(codigo),
  plugin   text not null,
  status   text not null check (status in ('Disponivel', 'Pendente', 'Ativo', 'Recusado')),
  primary key (empresa, plugin)
);

create table if not exists public.pedidos_plugin (
  id             uuid primary key default gen_random_uuid(),
  empresa        text not null references public.empresas(codigo),
  empresa_nome   text not null,
  plugin         text not null,
  status         text not null default 'Pendente',
  pedido_por     text not null,
  em             bigint not null,
  respondido_por text not null default '',
  respondido_em  bigint not null default 0
);

create table if not exists public.pedidos_exclusao (
  id           uuid primary key default gen_random_uuid(),
  empresa      text not null references public.empresas(codigo),
  empresa_nome text not null,
  usuario      uuid not null,
  nome         text not null,
  contato      text not null,
  motivo       text not null default '',
  em           bigint not null,
  concluido_em bigint not null default 0,
  concluido_por text not null default ''
);

-- ---------- Quem está logado ----------

create or replace function public.minha_empresa() returns text
language sql stable security definer set search_path = public as $$
  select empresa from public.perfis where id = auth.uid() and ativo and not excluido and not travado
$$;

create or replace function public.meu_papel() returns text
language sql stable security definer set search_path = public as $$
  select papel from public.perfis where id = auth.uid() and ativo and not excluido and not travado
$$;

create or replace function public.sou_adm() returns boolean
language sql stable as $$ select coalesce(public.meu_papel() = 'ADM', false) $$;

create or replace function public.sou_suporte() returns boolean
language sql stable as $$ select coalesce(public.meu_papel() = 'SUPORTE', false) $$;

create or replace function public.da_minha_empresa(e text) returns boolean
language sql stable as $$ select e = public.minha_empresa() $$;

-- ---------- Funções do servidor (rodam no banco, com as regras) ----------

-- Próximo número de OS da empresa de quem chama
create or replace function public.proxima_os() returns int
language plpgsql security definer set search_path = public as $$
declare n int; e text := public.minha_empresa();
begin
  if e is null then raise exception 'Sem acesso.'; end if;
  insert into public.contadores (empresa, ultima_os) values (e, 0) on conflict (empresa) do nothing;
  update public.contadores set ultima_os = ultima_os + 1 where empresa = e returning ultima_os into n;
  return n;
end $$;

-- Auditoria: nome, papel e empresa vêm do perfil de quem está logado
create or replace function public.auditoria_preenche() returns trigger
language plpgsql security definer set search_path = public as $$
declare p record;
begin
  if auth.uid() is null then return new; end if; -- funções do servidor (chave secreta)
  select nome, papel, empresa into p from public.perfis where id = auth.uid();
  if p is null then raise exception 'Sem acesso.'; end if;
  new.por_id   := auth.uid();
  new.por_nome := p.nome;
  new.papel    := case p.papel when 'ADM' then 'Administrador' when 'TECNICO' then 'Técnico' else 'Suporte SYNCRONAG' end;
  if p.papel <> 'SUPORTE' then new.empresa := p.empresa; end if;
  new.em := (extract(epoch from now()) * 1000)::bigint;
  return new;
end $$;
drop trigger if exists auditoria_preenche on public.auditoria;
create trigger auditoria_preenche before insert on public.auditoria
  for each row execute function public.auditoria_preenche();

-- Estoque: técnico só mexe na quantidade (baixa pela OS); preço, custo e mínimo só o ADM
create or replace function public.estoque_protege() returns trigger
language plpgsql as $$
begin
  if auth.uid() is null then return new; end if; -- funções do servidor
  if not public.sou_adm() and (new.custo <> old.custo or new.preco <> old.preco or new.minimo <> old.minimo
      or new.nome <> old.nome or new.unidade <> old.unidade or new.empresa <> old.empresa) then
    raise exception 'Só o administrador altera preço, custo e estoque mínimo.';
  end if;
  return new;
end $$;
drop trigger if exists estoque_protege on public.estoque;
create trigger estoque_protege before update on public.estoque
  for each row execute function public.estoque_protege();

-- Perfis: ninguém muda a própria empresa/papel; ADM só mexe em técnico da própria empresa
create or replace function public.perfis_protege() returns trigger
language plpgsql as $$
begin
  if auth.uid() is null or public.sou_suporte() then return new; end if; -- servidor / suporte
  if new.empresa <> old.empresa or new.papel <> old.papel or new.id <> old.id then
    raise exception 'Alteração não permitida.';
  end if;
  if old.papel = 'ADM' and old.id <> auth.uid() then
    raise exception 'Administradores só são alterados pelo suporte SYNCRONAG.';
  end if;
  -- No próprio perfil: o ADM só muda o nome; o técnico não muda nada (quem altera é o ADM)
  if old.id = auth.uid() then
    if (new.login, new.unidade, new.ativo, new.falhas, new.espera_ate, new.travado, new.excluido)
       is distinct from (old.login, old.unidade, old.ativo, old.falhas, old.espera_ate, old.travado, old.excluido)
       or (old.papel <> 'ADM' and new.nome <> old.nome) then
      raise exception 'Alteração não permitida.';
    end if;
  end if;
  return new;
end $$;
drop trigger if exists perfis_protege on public.perfis;
create trigger perfis_protege before update on public.perfis
  for each row execute function public.perfis_protege();

-- ---------- RLS: ligar em todas as tabelas ----------

alter table public.empresas         enable row level security;
alter table public.unidades         enable row level security;
alter table public.perfis           enable row level security;
alter table public.ordens           enable row level security;
alter table public.contadores       enable row level security;
alter table public.estoque          enable row level security;
alter table public.movimentos       enable row level security;
alter table public.avisos           enable row level security;
alter table public.auditoria        enable row level security;
alter table public.config           enable row level security;
alter table public.plugins          enable row level security;
alter table public.pedidos_plugin   enable row level security;
alter table public.pedidos_exclusao enable row level security;

-- ---------- Políticas (quem vê / cria / altera). Não há nenhuma de DELETE. ----------

-- empresas: cada um vê a sua; ADM renomeia a sua; suporte vê todas
drop policy if exists empresas_ver on public.empresas;
create policy empresas_ver on public.empresas for select to authenticated
  using (public.da_minha_empresa(codigo) or public.sou_suporte());
drop policy if exists empresas_adm on public.empresas;
create policy empresas_adm on public.empresas for update to authenticated
  using (public.sou_adm() and public.da_minha_empresa(codigo))
  with check (public.sou_adm() and public.da_minha_empresa(codigo));
drop policy if exists empresas_suporte on public.empresas;
create policy empresas_suporte on public.empresas for all to authenticated
  using (public.sou_suporte()) with check (public.sou_suporte());

-- unidades
drop policy if exists unidades_ver on public.unidades;
create policy unidades_ver on public.unidades for select to authenticated
  using (public.da_minha_empresa(empresa) or public.sou_suporte());
drop policy if exists unidades_criar on public.unidades;
create policy unidades_criar on public.unidades for insert to authenticated
  with check (public.sou_adm() and public.da_minha_empresa(empresa));
drop policy if exists unidades_alterar on public.unidades;
create policy unidades_alterar on public.unidades for update to authenticated
  using (public.sou_adm() and public.da_minha_empresa(empresa))
  with check (public.sou_adm() and public.da_minha_empresa(empresa));

-- perfis: todos da empresa veem a equipe (assinatura pelo nome); ADM altera técnicos; cada um o próprio
drop policy if exists perfis_ver on public.perfis;
create policy perfis_ver on public.perfis for select to authenticated
  using (id = auth.uid() or public.da_minha_empresa(empresa) or public.sou_suporte());
drop policy if exists perfis_alterar on public.perfis;
create policy perfis_alterar on public.perfis for update to authenticated
  using ((public.sou_adm() and public.da_minha_empresa(empresa)) or id = auth.uid() or public.sou_suporte())
  with check ((public.sou_adm() and public.da_minha_empresa(empresa)) or id = auth.uid() or public.sou_suporte());
-- criar perfil: só pela função do servidor (Edge Function com a chave secreta), nunca pelo app

-- ordens
drop policy if exists ordens_ver on public.ordens;
create policy ordens_ver on public.ordens for select to authenticated
  using (public.da_minha_empresa(empresa));
drop policy if exists ordens_criar on public.ordens;
create policy ordens_criar on public.ordens for insert to authenticated
  with check (public.da_minha_empresa(empresa));
drop policy if exists ordens_alterar on public.ordens;
create policy ordens_alterar on public.ordens for update to authenticated
  using (public.da_minha_empresa(empresa) and status <> 'Entregue')
  with check (public.da_minha_empresa(empresa));

-- estoque e movimentos
drop policy if exists estoque_ver on public.estoque;
create policy estoque_ver on public.estoque for select to authenticated
  using (public.da_minha_empresa(empresa));
drop policy if exists estoque_criar on public.estoque;
create policy estoque_criar on public.estoque for insert to authenticated
  with check (public.sou_adm() and public.da_minha_empresa(empresa));
drop policy if exists estoque_alterar on public.estoque;
create policy estoque_alterar on public.estoque for update to authenticated
  using (public.da_minha_empresa(empresa)) with check (public.da_minha_empresa(empresa));
drop policy if exists movimentos_ver on public.movimentos;
create policy movimentos_ver on public.movimentos for select to authenticated
  using (public.da_minha_empresa(empresa));
drop policy if exists movimentos_criar on public.movimentos;
create policy movimentos_criar on public.movimentos for insert to authenticated
  with check (public.da_minha_empresa(empresa));

-- avisos: todos da empresa criam (as ações do técnico viram aviso); só o ADM lê e marca como lido
drop policy if exists avisos_ver on public.avisos;
create policy avisos_ver on public.avisos for select to authenticated
  using ((public.sou_adm() and public.da_minha_empresa(empresa)) or (public.sou_suporte() and empresa = 'syncronag'));
drop policy if exists avisos_criar on public.avisos;
create policy avisos_criar on public.avisos for insert to authenticated
  with check (public.da_minha_empresa(empresa) or public.sou_suporte() or empresa = 'syncronag');
drop policy if exists avisos_marcar on public.avisos;
create policy avisos_marcar on public.avisos for update to authenticated
  using (public.sou_adm() and public.da_minha_empresa(empresa))
  with check (public.sou_adm() and public.da_minha_empresa(empresa));

-- auditoria: todos registram; só o ADM consulta; ninguém altera nem apaga
drop policy if exists auditoria_criar on public.auditoria;
create policy auditoria_criar on public.auditoria for insert to authenticated
  with check (public.da_minha_empresa(empresa) or public.sou_suporte());
drop policy if exists auditoria_ver on public.auditoria;
create policy auditoria_ver on public.auditoria for select to authenticated
  using (public.sou_adm() and public.da_minha_empresa(empresa));

-- config: todos leem; só o ADM grava
drop policy if exists config_ver on public.config;
create policy config_ver on public.config for select to authenticated
  using (public.da_minha_empresa(empresa));
drop policy if exists config_criar on public.config;
create policy config_criar on public.config for insert to authenticated
  with check (public.sou_adm() and public.da_minha_empresa(empresa));
drop policy if exists config_alterar on public.config;
create policy config_alterar on public.config for update to authenticated
  using (public.sou_adm() and public.da_minha_empresa(empresa))
  with check (public.sou_adm() and public.da_minha_empresa(empresa));

-- plugins: a empresa vê o seu status; só o suporte muda; o ADM pode marcar "Pendente" (pedido)
drop policy if exists plugins_ver on public.plugins;
create policy plugins_ver on public.plugins for select to authenticated
  using (public.da_minha_empresa(empresa) or public.sou_suporte());
drop policy if exists plugins_pedir on public.plugins;
create policy plugins_pedir on public.plugins for insert to authenticated
  with check (public.sou_adm() and public.da_minha_empresa(empresa) and status = 'Pendente');
drop policy if exists plugins_repedir on public.plugins;
create policy plugins_repedir on public.plugins for update to authenticated
  using (public.sou_adm() and public.da_minha_empresa(empresa) and status <> 'Ativo')
  with check (public.sou_adm() and public.da_minha_empresa(empresa) and status = 'Pendente');
drop policy if exists plugins_suporte on public.plugins;
create policy plugins_suporte on public.plugins for all to authenticated
  using (public.sou_suporte()) with check (public.sou_suporte());

drop policy if exists pedidos_plugin_ver on public.pedidos_plugin;
create policy pedidos_plugin_ver on public.pedidos_plugin for select to authenticated
  using (public.da_minha_empresa(empresa) or public.sou_suporte());
drop policy if exists pedidos_plugin_criar on public.pedidos_plugin;
create policy pedidos_plugin_criar on public.pedidos_plugin for insert to authenticated
  with check (public.sou_adm() and public.da_minha_empresa(empresa));
drop policy if exists pedidos_plugin_responder on public.pedidos_plugin;
create policy pedidos_plugin_responder on public.pedidos_plugin for update to authenticated
  using (public.sou_suporte()) with check (public.sou_suporte());

-- pedidos de exclusão: cada um pede a sua; o suporte vê e conclui
drop policy if exists exclusao_criar on public.pedidos_exclusao;
create policy exclusao_criar on public.pedidos_exclusao for insert to authenticated
  with check (usuario = auth.uid() and public.da_minha_empresa(empresa));
drop policy if exists exclusao_ver on public.pedidos_exclusao;
create policy exclusao_ver on public.pedidos_exclusao for select to authenticated
  using (usuario = auth.uid() or public.sou_suporte());
drop policy if exists exclusao_concluir on public.pedidos_exclusao;
create policy exclusao_concluir on public.pedidos_exclusao for update to authenticated
  using (public.sou_suporte()) with check (public.sou_suporte());

-- ---------- Permissões da API (só para quem está logado; visitante não vê nada) ----------

revoke all on all tables in schema public from anon;
grant select, insert, update on
  public.empresas, public.unidades, public.perfis, public.ordens, public.estoque,
  public.movimentos, public.avisos, public.auditoria, public.config, public.plugins,
  public.pedidos_plugin, public.pedidos_exclusao
  to authenticated;
revoke update on public.auditoria from authenticated;  -- auditoria: só INSERT e SELECT
revoke update on public.movimentos from authenticated; -- histórico do estoque não se altera
grant execute on function public.proxima_os() to authenticated;
-- A função do servidor (chave secreta) precisa acessar tudo
grant usage on schema public to service_role;
grant all on all tables in schema public to service_role;
grant all on all sequences in schema public to service_role;
grant execute on all functions in schema public to service_role;
revoke execute on function public.proxima_os() from anon;

-- ---------- Primeira empresa: a própria SYNCRONAG (suporte) ----------
insert into public.empresas (codigo, nome) values ('syncronag', 'SYNCRONAG') on conflict do nothing;
