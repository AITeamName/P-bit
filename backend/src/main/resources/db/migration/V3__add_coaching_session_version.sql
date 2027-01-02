-- 코칭 세션 낙관적 잠금 (KAN-91). 동시에 들어온 상태 변경이 서로 덮어쓰지 않게 한다
ALTER TABLE coaching_sessions ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
