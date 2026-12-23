# FocusTube `CLOUD_PRO` Proxy (Cloudflare Worker + D1 + Stripe)

Серверний проксі для опційної підписки **`$2/міс` (`CLOUD_PRO`)** — для користувачів, яким не хочеться шукати й вставляти власний API-ключ.
*(BYOK та локальний офлайн ML-фільтр завжди залишаються безкоштовними.)*

## Що всередині
- `GET /health` — перевірка стану сервісу.
- `POST /checkout` — створює Stripe Checkout Session (`mode=subscription`) для `$2/міс`.
- `POST /webhook/stripe` — перевіряє `Stripe-Signature` (HMAC-SHA256) і оновлює статус у D1 (`checkout.session.completed`, `customer.subscription.updated`, `customer.subscription.deleted`, `invoice.payment_failed`).
- `POST /token/exchange` — обмінює `sessionId` на короткоживучий HMAC-SHA256 JWT (`24 год`).
- `POST /classify` — перевіряє JWT + живий статус підписки у D1 + невидимий антиспам (`30 req/хв`) → **глобальний знеособлений D1-кеш** (`video_cache`) → **Gemini (`gemini-3.5-flash-lite` + fallback `gemini-flash-latest`)**.

## Швидкий деплой (тестовий режим Stripe)
```bash
cd proxy
npm install
npx wrangler d1 create focustube-db
# Встав database_id у wrangler.toml
npm run db:init:remote

# Додай секрети (для тестів використовуй Stripe sk_test_... / whsec_...)
npx wrangler secret put GEMINI_API_KEY
npx wrangler secret put JWT_SECRET
npx wrangler secret put STRIPE_SECRET_KEY
npx wrangler secret put STRIPE_WEBHOOK_SECRET
npx wrangler secret put STRIPE_PRICE_ID

npm run deploy
```

> **Приватність:** у `video_cache` зберігається лише SHA-256 хеш нормалізованих метаданих (`type|title|channel|lang`) та вердикт — без прив'язки до ідентичності чи історії користувача. Перед оплатою обов'язково покажіть коротке повідомлення про це в UI.
