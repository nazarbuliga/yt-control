-- FocusTube CLOUD_PRO D1 Schema

CREATE TABLE IF NOT EXISTS subscriptions (
    sub_id TEXT PRIMARY KEY,              -- Stripe customer ID (cus_...) or future Play/MoR ID
    stripe_subscription_id TEXT UNIQUE,   -- Stripe sub_...
    stripe_session_id TEXT UNIQUE,        -- Latest Checkout session cs_...
    tier TEXT NOT NULL DEFAULT 'FREE',    -- 'FREE' | 'CLOUD_PRO'
    status TEXT NOT NULL DEFAULT 'inactive', -- 'active' | 'trialing' | 'past_due' | 'canceled' | 'inactive'
    current_period_end INTEGER NOT NULL DEFAULT 0, -- Unix epoch seconds
    updated_at INTEGER NOT NULL
);

-- Anonymized global classification cache (no user identifiers stored)
CREATE TABLE IF NOT EXISTS video_cache (
    cache_key TEXT PRIMARY KEY,           -- SHA-256 hex of normalized (type|title|channel|lang)
    allow INTEGER NOT NULL,               -- 1 or 0
    category TEXT NOT NULL,               -- 'EDUCATION' | 'ENTERTAINMENT' | 'SHORTS'
    reason TEXT NOT NULL,
    lang TEXT NOT NULL,
    created_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_video_cache_created_at ON video_cache(created_at);

-- Invisible anti-abuse burst rate limiter (per-minute window per subscriber)
CREATE TABLE IF NOT EXISTS rate_windows (
    sub_id TEXT NOT NULL,
    window_minute INTEGER NOT NULL,       -- Math.floor(Date.now() / 60000)
    count INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (sub_id, window_minute)
);
