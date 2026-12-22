-- erg-system#296: new tier Lục bảo (lb) between Bạch kim and Kim cương; a Kim cương division now takes 3000 XP instead of 2200.
-- Owner 22/12/2026: every Kim cương student moves to Lục bảo at the same division, then one step up as compensation:
-- kc 4 -> lb 3, kc 3 -> lb 2, kc 2 -> lb 1, kc 1 -> kc 4. XP stays (at most 2200, inside every new division). Division 1 may have
-- been in a series: it ends, the promotion is given. Every expression below reads the old division.
-- Forced RLS: the migration acts on all tenants (transaction-local).
select set_config('app.maintenance_mode', 'true', true);

-- One history row per student, in their latest season, when that one was Kim cương.
insert into student_rank_lp_change (id, tenant_id, student_id, season_key, assignment_id, kind, delta, reasons, lp_after, tier_key, division, at)
select md5(tenant_id || '|' || student_id || '|' || season_key || '|LB_ADDED')::uuid::text, tenant_id, student_id, season_key, null,
       'LB_ADDED', 0, 'LB_ADDED:0', lp, case when division = 1 then 'kc' else 'lb' end, case when division = 1 then 4 else division - 1 end, now()
from (select distinct on (tenant_id, student_id) * from student_rank order by tenant_id, student_id, updated_at desc) r
where r.tier_key = 'kc';

-- A move not seen yet would still celebrate the old Kim cương: show the new rank. Seen moves stay as they happened.
update student_rank_move m
set from_key = case when m.from_key = 'kc' and m.from_division > 1 then 'lb' else m.from_key end,
    from_division = case when m.from_key = 'kc' then case when m.from_division = 1 then 4 else m.from_division - 1 end else m.from_division end,
    to_key = case when m.to_key = 'kc' and m.to_division > 1 then 'lb' else m.to_key end,
    to_division = case when m.to_key = 'kc' then case when m.to_division = 1 then 4 else m.to_division - 1 end else m.to_division end
from student_rank r
where r.tenant_id = m.tenant_id and r.student_id = m.student_id and r.season_key = m.season_key
  and (m.from_key = 'kc' or m.to_key = 'kc') and m.at > coalesce(r.moves_seen_until, '-infinity'::timestamptz);

-- Whoever reached Kim cương has passed Lục bảo: its frame opens too. The earned Kim cương frame and a chosen frame stay.
insert into student_frame (tenant_id, student_id, tier_key, unlocked_at, school_year)
select tenant_id, student_id, 'lb', unlocked_at, school_year from student_frame where tier_key = 'kc'
on conflict (tenant_id, student_id, tier_key) do nothing;

update student_rank
set tier_key = case when division = 1 then 'kc' else 'lb' end, division = case when division = 1 then 4 else division - 1 end,
    in_series = false, series_wins = 0, series_losses = 0, updated_at = now()
where tier_key = 'kc';
