-- Owner 17/12/2026: after V239 the deploy replay (marker xp-v8) folded the whole season again under the V2 bars and wrote one "RULES"
-- change that moved students down (e.g. Sắt 2 · 172 XP -> Sắt 4 · 33 XP for -10 XP). The replay no longer folds (StudentRankJob).
-- Here each student hit gets back the rank of their last change before that RULES row; the RULES row, its move and every later row
-- go, and the replay marker goes too, so the next sweep appends the later hand-ins again from the restored rank.
-- Forced RLS: the migration acts on all tenants (transaction-local).
select set_config('app.maintenance_mode', 'true', true);

create temporary table rank_bad_rules on commit drop as
select distinct on (c.tenant_id, c.student_id, c.season_key) c.tenant_id, c.student_id, c.season_key, c.at
from student_rank_lp_change c
where c.kind = 'RULES'
  and c.at >= (select min(v.at) from student_rank_lp_change v where v.kind = 'RULES_V2' and v.tenant_id = c.tenant_id)
order by c.tenant_id, c.student_id, c.season_key, c.at;

update student_rank r
set tier_key = p.tier_key, division = p.division, lp = p.lp_after,
    -- shortcut: the series state before the RULES row is not logged; below Bạch kim there is no series, above it the current one stays.
    in_series = case when p.tier_key in ('go', 'sat', 'dong', 'bac', 'vang') then false else r.in_series end,
    series_wins = case when p.tier_key in ('go', 'sat', 'dong', 'bac', 'vang') then 0 else r.series_wins end,
    series_losses = case when p.tier_key in ('go', 'sat', 'dong', 'bac', 'vang') then 0 else r.series_losses end,
    updated_at = now()
from (
    select distinct on (b.tenant_id, b.student_id, b.season_key) b.tenant_id, b.student_id, b.season_key, c.tier_key, c.division, c.lp_after
    from rank_bad_rules b
    join student_rank_lp_change c on c.tenant_id = b.tenant_id and c.student_id = b.student_id and c.season_key = b.season_key
                                 and c.at < b.at and c.tier_key is not null
    order by b.tenant_id, b.student_id, b.season_key, c.at desc
) p
where r.tenant_id = p.tenant_id and r.student_id = p.student_id and r.season_key = p.season_key;

delete from student_rank_move m using rank_bad_rules b
where m.tenant_id = b.tenant_id and m.student_id = b.student_id and m.season_key = b.season_key and m.at >= b.at;

delete from student_rank_lp_change c using rank_bad_rules b
where c.tenant_id = b.tenant_id and c.student_id = b.student_id and c.season_key = b.season_key and c.at >= b.at;

delete from student_rank_replay where name = 'xp-v8' and tenant_id in (select tenant_id from rank_bad_rules);
