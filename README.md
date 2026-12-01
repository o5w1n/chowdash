# ChowDash

Campus food ordering and delivery for Academic City University (Accra, Ghana). Customers order from campus vendors, pay with MTN MoMo (via Paystack) or cash on delivery, and riders deliver to named hostels, halls and gates.

This repo holds **Phase 1: the Supabase backend**. The Android apps (customer, vendor, rider) and the admin dashboard come in later phases.

## Tech

- Supabase (Postgres, Auth, Storage, Realtime)
- Row-Level Security and PL/pgSQL RPCs
- Deno Edge Functions (Paystack)
- pgTAP (database tests) and Deno test (function tests)

## Features

- Isolates customer, vendor, rider and admin data with RLS.
- Computes prices, fees, commission and rider payouts on the server, in integer pesewas.
- Takes MTN MoMo payments through Paystack, with an HMAC-verified, idempotent webhook.
- Supports cash on delivery, capped at GH₵ 100 per order.
- Lets riders claim jobs from an open pool without double-claims (`FOR UPDATE SKIP LOCKED`).
- Confirms delivery with a customer PIN plus a proof-of-delivery photo.
- Onboards vendors and riders by application, pending admin approval.
- Streams live order status and customer–rider chat through Realtime.
- Records vendor earnings, rider earnings and rider cash in append-only ledgers.

## How to Run

Prerequisites: Node.js, Docker Desktop, and [Deno](https://deno.com) for the function tests.

1. Install dependencies:

   ```bash
   npm install
   ```

2. Start the local Supabase stack:

   ```bash
   npx supabase start
   ```

3. Create `supabase/functions/.env` with your Paystack test key (the Supabase URL and keys are provided by the local stack):

   ```bash
   PAYSTACK_SECRET_KEY=sk_test_xxxxxxxx
   ```

4. Apply migrations and seed data (the seed uses placeholder campus locations):

   ```bash
   npm run db:reset
   ```

5. Run the database tests and advisors:

   ```bash
   npm run db:test
   npm run db:advisors
   ```

6. Serve the Edge Functions and run their tests:

   ```bash
   npx supabase functions serve --env-file supabase/functions/.env
   cd supabase/functions
   deno test --allow-env --allow-net
   ```
