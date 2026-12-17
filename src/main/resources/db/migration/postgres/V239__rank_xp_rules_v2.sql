-- Owner 16/12/2026: new XP rules for hand-ins from 17/12/2026 on (RankEngine.Rules.V2). Written XP stays; each ledger row now keeps
-- what its XP was computed from, so students and teachers can check it.
-- Forced RLS: the migration acts on all tenants (transaction-local).
select set_config('app.maintenance_mode', 'true', true);

alter table student_rank_lp_change
    add column from_tier varchar(8),
    add column run_no integer,
    add column correct_count integer,
    add column question_count integer;

-- A division takes more XP now: everyone keeps tier, division and how full the bar is. The row says so, with 0 XP gained or lost.
update student_rank set lp = lp * (case tier_key when 'go' then 200 when 'sat' then 300 when 'dong' then 450 when 'bac' then 700
                                                 when 'vang' then 1000 when 'bk' then 1500 else 2200 end)
                               / (case tier_key when 'go' then 100 when 'sat' then 150 when 'dong' then 200 when 'bac' then 300
                                                when 'vang' then 400 when 'bk' then 500 else 600 end)
where tier_key is not null and tier_key <> 'ct';

insert into student_rank_lp_change (id, tenant_id, student_id, season_key, assignment_id, kind, delta, reasons, lp_after, tier_key, division, at)
select md5(tenant_id || '|' || student_id || '|' || season_key || '|RULES_V2')::uuid::text, tenant_id, student_id, season_key, null,
       'RULES_V2', 0, 'RULES_V2:0', lp, tier_key, division, now()
from student_rank where tier_key is not null and tier_key <> 'ct' and lp > 0;
