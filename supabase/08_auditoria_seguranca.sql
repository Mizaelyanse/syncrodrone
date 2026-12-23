-- SYNCRONAG · Supabase · 08 · Correções da auditoria de segurança (dez/2026). Pode rodar de novo.
-- * Avisos: só o suporte manda "Mensagens da SYNCRONAG"; a caixa da SYNCRONAG só recebe alertas de segurança
--   de quem tem empresa (sem spam de contas sem empresa).
-- * OS: o número dentro do documento é sempre o da coluna (bloqueia injeção no painel web);
--   o histórico só cresce; técnico não volta etapa nem mexe em pagamento/desconto (igual ao app).
-- * Clientes: o id dentro do documento é sempre o da coluna.
-- * Funções internas: o visitante (sem login) não executa nada além do acompanhamento do cliente.

-- ---------- Avisos ----------
drop policy if exists avisos_criar on public.avisos;
create policy avisos_criar on public.avisos for insert to authenticated
  with check (
    public.sou_suporte()
    or (public.da_minha_empresa(empresa) and categoria <> 'syncronag')
    or (empresa = 'syncronag' and public.minha_empresa() is not null and categoria = 'seguranca')
  );

-- ---------- Ordens de serviço ----------
create or replace function public.ordens_protege() returns trigger
language plpgsql security definer set search_path = public as $$
declare adm boolean;
begin
  -- O documento sempre carrega o número e o status verdadeiros da OS
  new.dados := jsonb_set(new.dados, '{numero}', to_jsonb(new.numero));
  if jsonb_typeof(new.dados -> 'historico') is distinct from 'array' then
    new.dados := jsonb_set(new.dados, '{historico}', '[]'::jsonb);
  end if;
  if tg_op = 'INSERT' or auth.uid() is null then return new; end if; -- funções do servidor
  adm := public.sou_adm() or public.sou_suporte();
  if new.empresa <> old.empresa or new.numero <> old.numero then
    raise exception 'Alteração não permitida.';
  end if;
  -- Histórico só cresce (nada some)
  if not (new.dados -> 'historico') @> coalesce(old.dados -> 'historico', '[]'::jsonb) then
    raise exception 'O andamento da OS não pode ser apagado.';
  end if;
  if not adm then
    -- Técnico: não sai de "Pronto" (só para Entregue) e não volta para "Recebido"
    if old.status = 'Pronto' and new.status not in ('Pronto', 'Entregue') then
      raise exception 'Só o administrador pode voltar a etapa da OS.';
    end if;
    if new.status = 'Recebido' and old.status <> 'Recebido' then
      raise exception 'Só o administrador pode voltar a etapa da OS.';
    end if;
    -- Pagamentos e descontos: só o administrador
    if (new.dados #> '{cobranca,pagamentos}') is distinct from (old.dados #> '{cobranca,pagamentos}') and old.dados -> 'cobranca' <> 'null'::jsonb
       or (new.dados #> '{cobranca,desconto}') is distinct from (old.dados #> '{cobranca,desconto}') and old.dados -> 'cobranca' <> 'null'::jsonb
       or (new.dados #> '{orcamento,desconto}') is distinct from (old.dados #> '{orcamento,desconto}') and old.dados -> 'orcamento' <> 'null'::jsonb then
      raise exception 'Pagamentos e descontos só o administrador altera.';
    end if;
  end if;
  return new;
end $$;
drop trigger if exists ordens_protege on public.ordens;
create trigger ordens_protege before insert or update on public.ordens
  for each row execute function public.ordens_protege();

-- ---------- Clientes ----------
create or replace function public.clientes_protege() returns trigger
language plpgsql as $$
begin
  new.dados := jsonb_set(new.dados, '{id}', to_jsonb(new.id::text));
  if tg_op = 'UPDATE' and new.empresa <> old.empresa then raise exception 'Alteração não permitida.'; end if;
  return new;
end $$;
drop trigger if exists clientes_protege on public.clientes;
create trigger clientes_protege before insert or update on public.clientes
  for each row execute function public.clientes_protege();

-- ---------- Funções: só para quem está logado ----------
do $$
declare f text;
begin
  foreach f in array array['proxima_os()', 'tem_permissao(text)', 'minha_empresa()', 'meu_papel()', 'sou_adm()',
                           'sou_suporte()', 'da_minha_empresa(text)'] loop
    execute format('revoke execute on function public.%s from public, anon', f);
    execute format('grant execute on function public.%s to authenticated, service_role', f);
  end loop;
end $$;
