-- Pedido de auditoria com selo: o ADM pede pelo app ou pelo painel; o suporte é avisado,
-- chama no WhatsApp e envia o PDF com selo. Quem pediu, de qual empresa e quando: o servidor preenche.

create table if not exists public.pedidos_selo (
  id            uuid primary key default gen_random_uuid(),
  empresa       text not null references public.empresas(codigo) on delete cascade,
  empresa_nome  text not null default '',
  pedido_por    text not null default '',
  pedido_por_id uuid,
  whatsapp      text not null,
  motivo        text not null default '',
  em            bigint not null default 0,
  status        text not null default 'Pendente', -- Pendente | Enviado
  atendido_por  text not null default '',
  atendido_em   bigint not null default 0,
  alterado_em   timestamptz not null default now()
);
alter table public.pedidos_selo enable row level security;

drop policy if exists pedidos_selo_ver on public.pedidos_selo;
create policy pedidos_selo_ver on public.pedidos_selo for select to authenticated
  using (sou_suporte() or (tem_permissao('auditoria') and da_minha_empresa(empresa)));
drop policy if exists pedidos_selo_criar on public.pedidos_selo;
create policy pedidos_selo_criar on public.pedidos_selo for insert to authenticated
  with check (tem_permissao('auditoria') and da_minha_empresa(empresa));
drop policy if exists pedidos_selo_atender on public.pedidos_selo;
create policy pedidos_selo_atender on public.pedidos_selo for update to authenticated
  using (sou_suporte()) with check (sou_suporte());
revoke all on public.pedidos_selo from anon;
grant select, insert, update on public.pedidos_selo to authenticated;

create or replace function public.pedidos_selo_preenche() returns trigger
language plpgsql security definer set search_path = public as $$
declare p record; v_agora bigint := (extract(epoch from now()) * 1000)::bigint; n int;
begin
  if tg_op = 'INSERT' then
    select nome, empresa into p from perfis where id = auth.uid();
    if p is null then raise exception 'Sem acesso.'; end if;
    new.id := gen_random_uuid(); new.empresa := p.empresa; new.pedido_por := p.nome; new.pedido_por_id := auth.uid();
    select nome into new.empresa_nome from empresas where codigo = p.empresa;
    new.em := v_agora; new.status := 'Pendente'; new.atendido_por := ''; new.atendido_em := 0;
    new.whatsapp := regexp_replace(coalesce(new.whatsapp, ''), '\D', '', 'g');
    if length(new.whatsapp) < 10 or length(new.whatsapp) > 13 then raise exception 'Informe o WhatsApp com DDD.'; end if;
    new.motivo := left(trim(coalesce(new.motivo, '')), 500);
    select count(*) into n from pedidos_selo where empresa = p.empresa and status = 'Pendente';
    if n >= 3 then raise exception 'Já existem pedidos aguardando a SYNCRONAG. Em breve entraremos em contato.'; end if;
    -- Avisa o suporte (o app do suporte notifica)
    insert into avisos (empresa, numero, titulo, texto, em, categoria)
      values ('syncronag', 0, 'Pedido de auditoria com selo', new.empresa_nome || ' · ' || new.pedido_por || ' · WhatsApp ' || new.whatsapp, v_agora, 'seguranca');
    insert into auditoria (empresa, acao) values (p.empresa, 'Pediu à SYNCRONAG a auditoria em PDF com selo (WhatsApp ' || new.whatsapp || ')');
  else
    -- Suporte só muda o atendimento; o resto do pedido fica como foi feito
    new.id := old.id; new.empresa := old.empresa; new.empresa_nome := old.empresa_nome; new.pedido_por := old.pedido_por;
    new.pedido_por_id := old.pedido_por_id; new.whatsapp := old.whatsapp; new.motivo := old.motivo; new.em := old.em;
    if new.status = 'Enviado' and old.status <> 'Enviado' then
      select nome into new.atendido_por from perfis where id = auth.uid();
      new.atendido_em := v_agora;
      insert into avisos (empresa, numero, titulo, texto, em, categoria)
        values (old.empresa, 0, 'Auditoria com selo enviada', 'A SYNCRONAG enviou o PDF da auditoria com selo pelo WhatsApp ' || old.whatsapp || '.', v_agora, 'syncronag');
    end if;
  end if;
  return new;
end $$;
drop trigger if exists pedidos_selo_preenche on public.pedidos_selo;
create trigger pedidos_selo_preenche before insert or update on public.pedidos_selo
  for each row execute function public.pedidos_selo_preenche();
