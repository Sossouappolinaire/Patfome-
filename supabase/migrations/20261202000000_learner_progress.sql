create table if not exists public.learner_progress (
    user_id uuid primary key references auth.users (id) on delete cascade,
    progress jsonb not null default '{}'::jsonb,
    updated_at timestamptz not null default now(),
    constraint learner_progress_progress_object
        check (jsonb_typeof(progress) = 'object')
);

alter table public.learner_progress enable row level security;

revoke all on table public.learner_progress from anon, public;
grant select, insert, update on table public.learner_progress to authenticated;

drop policy if exists learner_progress_select_own on public.learner_progress;
create policy learner_progress_select_own
    on public.learner_progress
    for select
    to authenticated
    using (auth.uid() = user_id);

drop policy if exists learner_progress_insert_own on public.learner_progress;
create policy learner_progress_insert_own
    on public.learner_progress
    for insert
    to authenticated
    with check (auth.uid() = user_id);

drop policy if exists learner_progress_update_own on public.learner_progress;
create policy learner_progress_update_own
    on public.learner_progress
    for update
    to authenticated
    using (auth.uid() = user_id)
    with check (auth.uid() = user_id);

create or replace function public.set_learner_progress_updated_at()
returns trigger
language plpgsql
set search_path = public
as $$
begin
    new.updated_at = now();
    return new;
end;
$$;

drop trigger if exists learner_progress_set_updated_at on public.learner_progress;
create trigger learner_progress_set_updated_at
    before update on public.learner_progress
    for each row
    execute function public.set_learner_progress_updated_at();

create or replace function public.merge_progress_documents(
    p_current jsonb,
    p_incoming jsonb
)
returns jsonb
language plpgsql
immutable
set search_path = public, pg_temp
as $$
declare
    v_reset_at bigint := greatest(
        coalesce((p_current ->> '__reset_at')::bigint, 0),
        coalesce((p_incoming ->> '__reset_at')::bigint, 0)
    );
    v_result jsonb := jsonb_build_object('__reset_at', v_reset_at);
    v_key text;
    v_old jsonb;
    v_new jsonb;
    v_selected jsonb;
    v_old_at bigint;
    v_new_at bigint;
begin
    for v_key in
        select key from jsonb_object_keys(coalesce(p_current, '{}'::jsonb)) as current_keys(key)
        union
        select key from jsonb_object_keys(coalesce(p_incoming, '{}'::jsonb)) as incoming_keys(key)
    loop
        if v_key = '__reset_at' then
            continue;
        end if;

        v_old := p_current -> v_key;
        v_new := p_incoming -> v_key;
        if v_old is not null and jsonb_typeof(v_old) <> 'object' then
            v_old := jsonb_build_object('value', v_old, 'updated_at', 0);
        end if;
        if v_new is not null and jsonb_typeof(v_new) <> 'object' then
            v_new := jsonb_build_object('value', v_new, 'updated_at', 0);
        end if;

        if v_old is not null
           and coalesce((v_old ->> 'updated_at')::bigint, 0) < v_reset_at then
            v_old := null;
        end if;
        if v_new is not null
           and coalesce((v_new ->> 'updated_at')::bigint, 0) < v_reset_at then
            v_new := null;
        end if;

        if v_old is null then
            v_selected := v_new;
        elsif v_new is null then
            v_selected := v_old;
        else
            v_old_at := coalesce((v_old ->> 'updated_at')::bigint, 0);
            v_new_at := coalesce((v_new ->> 'updated_at')::bigint, 0);

            if left(v_key, 5) = 'note_'
               and jsonb_typeof(v_old -> 'value') = 'number'
               and jsonb_typeof(v_new -> 'value') = 'number' then
                if (v_old ->> 'value')::numeric > (v_new ->> 'value')::numeric then
                    v_selected := v_old;
                elsif (v_new ->> 'value')::numeric > (v_old ->> 'value')::numeric then
                    v_selected := v_new;
                else
                    v_selected := case when v_old_at > v_new_at then v_old else v_new end;
                end if;
            elsif v_key = 'dernier_jour'
                  and jsonb_typeof(v_old -> 'value') = 'number'
                  and jsonb_typeof(v_new -> 'value') = 'number' then
                if (v_old ->> 'value')::bigint > (v_new ->> 'value')::bigint then
                    v_selected := v_old;
                elsif (v_new ->> 'value')::bigint > (v_old ->> 'value')::bigint then
                    v_selected := v_new;
                else
                    v_selected := case when v_old_at > v_new_at then v_old else v_new end;
                end if;
            else
                v_selected := case when v_old_at > v_new_at then v_old else v_new end;
            end if;
        end if;

        if v_selected is not null then
            v_result := v_result || jsonb_build_object(v_key, v_selected);
        end if;
    end loop;
    return v_result;
end;
$$;

create or replace function public.merge_learner_progress(p_progress jsonb)
returns jsonb
language plpgsql
set search_path = public, pg_temp
as $$
declare
    v_user_id uuid := auth.uid();
    v_current jsonb;
    v_merged jsonb;
begin
    if v_user_id is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if jsonb_typeof(p_progress) <> 'object' then
        raise exception 'Progress must be a JSON object' using errcode = '22023';
    end if;

    insert into public.learner_progress (user_id, progress)
    values (v_user_id, '{}'::jsonb)
    on conflict (user_id) do nothing;

    select progress
      into v_current
      from public.learner_progress
     where user_id = v_user_id
     for update;

    v_merged := public.merge_progress_documents(
        coalesce(v_current, '{}'::jsonb),
        p_progress
    );

    update public.learner_progress
       set progress = v_merged
     where user_id = v_user_id;

    return v_merged;
end;
$$;

revoke all on function public.merge_progress_documents(jsonb, jsonb) from public, anon;
revoke all on function public.merge_learner_progress(jsonb) from public, anon;
grant execute on function public.merge_progress_documents(jsonb, jsonb) to authenticated;
grant execute on function public.merge_learner_progress(jsonb) to authenticated;
