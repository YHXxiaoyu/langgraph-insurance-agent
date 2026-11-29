-- 理赔列表按「用户 + 提交时间倒序」分页，补一个匹配的索引。
-- 原来的 idx_claims_user(biz) 只有 user_id，排序仍要 filesort；
-- 这个索引让「我的理赔」分页直接走索引顺序。
CREATE INDEX idx_claims_user_submitted ON claims (user_id, submitted_at DESC);
