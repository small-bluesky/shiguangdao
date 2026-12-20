-- ============================================================
-- 拾光岛 MVP 全量建表 DDL（T2.1.1）
-- 依据：design.md §2.3.2（18 张表）；技术文档 §9
-- 约定：坐标一律 GCJ-02；时间存 UTC（TIMESTAMPTZ），显示按 Asia/Shanghai
--       幂等可重复执行（IF NOT EXISTS）
-- 建表顺序按外键依赖：coin_order 先于 coin_ledger
-- ============================================================

-- 1. 用户（手机号仅存哈希，§4.3-9）
CREATE TABLE IF NOT EXISTS "user" (
    id          BIGSERIAL PRIMARY KEY,
    phone_hash  VARCHAR(64)  NOT NULL UNIQUE,
    nickname    VARCHAR(30),
    avatar      VARCHAR(200),
    home_adcode INTEGER,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at  TIMESTAMPTZ
);

-- 2. 空间
CREATE TABLE IF NOT EXISTS space (
    id         BIGSERIAL PRIMARY KEY,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 3. 空间成员（一人一空间：left_at 为空的行 user_id 唯一，F6-R5）
CREATE TABLE IF NOT EXISTS member (
    space_id    BIGINT      NOT NULL REFERENCES space (id),
    user_id     BIGINT      NOT NULL REFERENCES "user" (id),
    display_name VARCHAR(30) NOT NULL,
    joined_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    left_at     TIMESTAMPTZ,
    PRIMARY KEY (space_id, user_id)
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_member_active_space
    ON member (user_id) WHERE left_at IS NULL;

-- 4. 邀请（有效期与一人一空间校验在服务层，F6 异常 1/2）
CREATE TABLE IF NOT EXISTS invite (
    code        VARCHAR(32) PRIMARY KEY,
    space_id    BIGINT      NOT NULL REFERENCES space (id),
    inviter_id  BIGINT      NOT NULL REFERENCES "user" (id),
    expires_at  TIMESTAMPTZ NOT NULL,
    accepted_by BIGINT      REFERENCES "user" (id),
    accepted_at TIMESTAMPTZ
);

-- 5. 来源笔记（不存正文、不存图；wish=存链接留言，F1-R16）
CREATE TABLE IF NOT EXISTS source (
    id           BIGSERIAL PRIMARY KEY,
    space_id     BIGINT       NOT NULL REFERENCES space (id),
    kind         VARCHAR(16)  NOT NULL CHECK (kind IN ('link', 'screenshot')),
    short_url    VARCHAR(500),
    title        VARCHAR(200),
    wish         VARCHAR(200),
    author       VARCHAR(60),
    published_on VARCHAR(10),
    created_by   BIGINT       NOT NULL REFERENCES "user" (id),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- 6. 点位（双坐标分离：poi_* 高德落点永不改，lng/lat 机位坐标拖图钉只改这两个，§6.1-5；
--        visited_at 全系统只由存档确认写，F2-R7/F5-R3）
CREATE TABLE IF NOT EXISTS spot (
    id          BIGSERIAL PRIMARY KEY,
    space_id    BIGINT        NOT NULL REFERENCES space (id),
    city_adcode INTEGER       NOT NULL,
    name        VARCHAR(30)   NOT NULL,
    kind        VARCHAR(4)    NOT NULL CHECK (kind IN ('机位', '街区', '景区', '美食', '玩')),
    dish        VARCHAR(40),
    how         VARCHAR(30),
    best_time   JSONB,
    amap_poi_id VARCHAR(32),
    poi_lng     DOUBLE PRECISION,
    poi_lat     DOUBLE PRECISION,
    lng         DOUBLE PRECISION,
    lat         DOUBLE PRECISION,
    match_score REAL,
    status      VARCHAR(12)   NOT NULL DEFAULT 'confirmed' CHECK (status IN ('confirmed', 'pending')),
    candidates  JSONB,
    visited_at  TIMESTAMPTZ,
    source_id   BIGINT        REFERENCES source (id),
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_spot_space_city ON spot (space_id, city_adcode);

-- 7. 谁想去（一行一个人；两行都在 = 都想去）
CREATE TABLE IF NOT EXISTS spot_want (
    spot_id    BIGINT      NOT NULL REFERENCES spot (id),
    user_id    BIGINT      NOT NULL REFERENCES "user" (id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (spot_id, user_id)
);

-- 8. 行程（版本化：改程只增版本不改旧版，§6.4-4）
CREATE TABLE IF NOT EXISTS trip (
    id          BIGSERIAL PRIMARY KEY,
    space_id    BIGINT       NOT NULL REFERENCES space (id),
    city_adcode INTEGER      NOT NULL,
    start_date  DATE        NOT NULL,
    days        SMALLINT     NOT NULL CHECK (days IN (1, 2, 3)),
    pace        VARCHAR(4)   NOT NULL CHECK (pace IN ('轻松', '正常', '暴走')),
    arrive_at    VARCHAR(5),
    status      VARCHAR(10)  NOT NULL DEFAULT 'planned' CHECK (status IN ('planned', 'done', 'archived')),
    version     INTEGER      NOT NULL DEFAULT 1,
    created_by  BIGINT       NOT NULL REFERENCES "user" (id),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- 9. 行程停靠（按版本存储）
CREATE TABLE IF NOT EXISTS trip_stop (
    trip_id   BIGINT      NOT NULL REFERENCES trip (id),
    version   INTEGER     NOT NULL,
    day       SMALLINT    NOT NULL,
    seq       SMALLINT    NOT NULL,
    spot_id   BIGINT      NOT NULL REFERENCES spot (id),
    arrive    VARCHAR(5)  NOT NULL,
    leave     VARCHAR(5)  NOT NULL,
    mode      VARCHAR(4)  NOT NULL,
    steps_est INTEGER     NOT NULL,
    PRIMARY KEY (trip_id, version, day, seq)
);

-- 10. 没排进（六种原因码，F4-R15）
CREATE TABLE IF NOT EXISTS trip_skip (
    trip_id      BIGINT     NOT NULL REFERENCES trip (id),
    version      INTEGER    NOT NULL,
    spot_id      BIGINT     NOT NULL REFERENCES spot (id),
    reason       VARCHAR(8) NOT NULL CHECK (reason IN ('TIME', 'SUNSET', 'CLOSED', 'STEPS', 'FAR', 'SEASON')),
    swap_spot_id BIGINT,
    PRIMARY KEY (trip_id, version, spot_id)
);

-- 11. 记忆（覆盖不删除：superseded_by；来源四类，§6.5）
CREATE TABLE IF NOT EXISTS memory (
    id            BIGSERIAL PRIMARY KEY,
    space_id      BIGINT       NOT NULL REFERENCES space (id),
    scope         VARCHAR(8)   NOT NULL CHECK (scope IN ('both', 'member')),
    member_id     BIGINT       REFERENCES "user" (id),
    kind          VARCHAR(16)  NOT NULL CHECK (kind IN ('start_time', 'step_cap', 'queue_tolerance',
                                                        'sunset_wait', 'interest', 'food', 'lodging', 'other')),
    value         VARCHAR(60),
    text          VARCHAR(60)  NOT NULL,
    source_type   VARCHAR(12)  NOT NULL CHECK (source_type IN ('archive', 'stats', 'trip_edit', 'link_note')),
    source_ref    VARCHAR(80),
    recorded_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    superseded_by BIGINT       REFERENCES memory (id),
    deleted_at    TIMESTAMPTZ,
    CONSTRAINT chk_memory_scope CHECK (
        (scope = 'both' AND member_id IS NULL) OR (scope = 'member' AND member_id IS NOT NULL)
    )
);

-- 12. 存档回答（两人分别回答，冲突两条都留，F5-R8）
CREATE TABLE IF NOT EXISTS archive_answer (
    trip_id    BIGINT       NOT NULL REFERENCES trip (id),
    user_id    BIGINT       NOT NULL REFERENCES "user" (id),
    q_key      VARCHAR(20)  NOT NULL,
    answer     VARCHAR(200) NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (trip_id, user_id, q_key)
);

-- 13. 充值订单（先于 coin_ledger 建：coin_ledger.order_id 引用本表）
CREATE TABLE IF NOT EXISTS coin_order (
    id              BIGSERIAL PRIMARY KEY,
    space_id        BIGINT       NOT NULL REFERENCES space (id),
    user_id         BIGINT       NOT NULL REFERENCES "user" (id),
    channel         VARCHAR(8)   NOT NULL CHECK (channel IN ('wechat', 'alipay')),
    amount_fen      BIGINT       NOT NULL,
    coins           INTEGER      NOT NULL,
    status          VARCHAR(12)  NOT NULL DEFAULT 'pending',
    provider_txn_id VARCHAR(64),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    paid_at         TIMESTAMPTZ
);

-- 14. 旅行币流水（idem_key 唯一约束兜底并发重试，F7-R6/F7-A2；
--         逐笔 balance_after 支撑按笔退款，F7-R7/F7-A3；
--         扣减行 ref_id 指向被扣的入账行 → "充值币扣到哪一笔"可查）
CREATE TABLE IF NOT EXISTS coin_ledger (
    id            BIGSERIAL PRIMARY KEY,
    space_id      BIGINT      NOT NULL REFERENCES space (id),
    user_id       BIGINT      NOT NULL REFERENCES "user" (id),
    kind          VARCHAR(4)  NOT NULL CHECK (kind IN ('paid', 'gift')),
    delta         INTEGER     NOT NULL,
    reason        VARCHAR(40) NOT NULL,
    ref_id        BIGINT      REFERENCES coin_ledger (id),
    order_id      BIGINT      REFERENCES coin_order (id),
    balance_after INTEGER     NOT NULL,
    idem_key      VARCHAR(68)  NOT NULL UNIQUE,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_coin_ledger_space ON coin_ledger (space_id, id);

-- 15. 提醒（去重键可追溯，F3-A2）
CREATE TABLE IF NOT EXISTS reminder (
    id           BIGSERIAL PRIMARY KEY,
    space_id     BIGINT       NOT NULL REFERENCES space (id),
    type         VARCHAR(12)  NOT NULL CHECK (type IN ('weather', 'partner_new', 'archive', 'pre_check')),
    dedupe_key   VARCHAR(80)  NOT NULL,
    facts        JSONB,
    target       VARCHAR(40),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at   TIMESTAMPTZ,
    dismissed_by BIGINT,
    dismissed_at TIMESTAMPTZ,
    pushed_at    TIMESTAMPTZ
);

-- 16. 用量记录（成本测算，§4.4-3；不记用户输入内容）
CREATE TABLE IF NOT EXISTS usage_log (
    id            BIGSERIAL PRIMARY KEY,
    space_id      BIGINT      REFERENCES space (id),
    action        VARCHAR(20) NOT NULL,
    llm_in        INTEGER,
    llm_out       INTEGER,
    ocr_pages     INTEGER,
    amap_search   INTEGER,
    amap_distance INTEGER,
    weather       INTEGER,
    ms            INTEGER,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 17. 设置（剪贴板识别/推送开关，F1-R4/F3-R15）
CREATE TABLE IF NOT EXISTS setting (
    user_id      BIGINT  PRIMARY KEY REFERENCES "user" (id),
    clipboard_on BOOLEAN NOT NULL DEFAULT TRUE,
    push_on      BOOLEAN NOT NULL DEFAULT TRUE
);

-- 18. 变更日志（增量同步：空间内单调 cursor，F4-R17/design §2.1.3.5）
CREATE TABLE IF NOT EXISTS change_log (
    id         BIGSERIAL PRIMARY KEY,
    space_id   BIGINT      NOT NULL REFERENCES space (id),
    cursor     BIGINT      NOT NULL,
    entity     VARCHAR(12) NOT NULL CHECK (entity IN ('spot', 'trip', 'memory', 'coin', 'reminder')),
    entity_id  BIGINT      NOT NULL,
    op         VARCHAR(6)  NOT NULL CHECK (op IN ('upsert', 'delete')),
    payload    JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_change_log_space_cursor ON change_log (space_id, cursor);