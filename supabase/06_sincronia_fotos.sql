-- SYNCRONAG · Supabase · 06 · Sincronização inteligente + fotos na nuvem. Pode rodar de novo.
--
-- 1) Cada linha guarda quando foi alterada pela última vez (o banco atualiza sozinho).
--    O celular pede só o que mudou desde a última vez, em vez de baixar tudo.
-- 2) Fotos e assinaturas das OS num cofre de arquivos privado: cada empresa só lê e grava
--    na própria pasta. Ninguém apaga nem substitui (auditoria).

create or replace function public.marca_alteracao() returns trigger
language plpgsql as $$ begin new.alterado_em := now(); return new; end $$;

do $$
declare t text;
begin
  foreach t in array array['empresas','unidades','perfis','ordens','estoque','movimentos','avisos',
                           'auditoria','config','plugins','pedidos_plugin','pedidos_exclusao'] loop
    execute format('alter table public.%I add column if not exists alterado_em timestamptz not null default now()', t);
    execute format('create index if not exists %I on public.%I (alterado_em)', t || '_alterado_em', t);
    execute format('drop trigger if exists marca_alteracao on public.%I', t);
    execute format('create trigger marca_alteracao before update on public.%I for each row execute function public.marca_alteracao()', t);
  end loop;
end $$;

-- ---------- Fotos ----------
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('fotos', 'fotos', false, 5242880, array['image/jpeg', 'image/png'])
on conflict (id) do nothing;

drop policy if exists fotos_ver on storage.objects;
create policy fotos_ver on storage.objects for select to authenticated
  using (bucket_id = 'fotos' and (storage.foldername(name))[1] = public.minha_empresa());
drop policy if exists fotos_enviar on storage.objects;
create policy fotos_enviar on storage.objects for insert to authenticated
  with check (bucket_id = 'fotos' and (storage.foldername(name))[1] = public.minha_empresa());
-- sem políticas de update/delete: foto enviada não é trocada nem apagada
