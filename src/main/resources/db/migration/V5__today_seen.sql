-- #99: when each PMO user last looked at the Today queue ("Changed since you last looked").
CREATE TABLE today_seen (
    username VARCHAR(120) PRIMARY KEY,
    seen_at  TIMESTAMP(6) WITH TIME ZONE NOT NULL
);
