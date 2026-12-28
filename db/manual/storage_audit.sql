-- PostgreSQL. Run on the bot database with its usual search_path.
-- Repeat at the same time of day to compare growth. Row estimates depend on ANALYZE.
BEGIN READ ONLY;
SET LOCAL statement_timeout = '15s';

SELECT now() AS sampled_at, schemaname, relname, n_live_tup, n_dead_tup,
       pg_total_relation_size(relid) AS total_bytes,
       pg_indexes_size(relid) AS index_bytes,
       last_autovacuum, last_autoanalyze
FROM pg_stat_user_tables
WHERE schemaname = current_schema()
ORDER BY total_bytes DESC;

SELECT indexrelname, idx_scan, pg_relation_size(indexrelid) AS index_bytes
FROM pg_stat_user_indexes
WHERE relid = 'sent_log'::regclass
ORDER BY index_bytes DESC;

-- Match the effective rentbot.sent-log.retention-days setting (default 90).
-- Sample after daily cleanup. The cap bounds the backlog count.
SELECT count(*) AS expired_confirmed_up_to_200001
FROM (SELECT 1 FROM sent_log
      WHERE sent_at < now() - interval '2160 hours' AND pending_until IS NULL
      LIMIT 200001) backlog;

SELECT count(*) AS pending, count(*) FILTER (WHERE pending_until <= now()) AS overdue
FROM sent_log WHERE pending_until IS NOT NULL;

SELECT (sent_at AT TIME ZONE 'Europe/Prague')::date AS local_day,
       count(*) AS deliveries, count(DISTINCT telegram_user_id) AS recipients
FROM sent_log WHERE sent_at >= now() - interval '14 days' AND pending_until IS NULL
GROUP BY 1 ORDER BY 1 DESC;
COMMIT;
