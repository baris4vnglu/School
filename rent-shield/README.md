# RentShield — Rental Scam Detector (TR / EN)

**AI452 project — "an idea that helps your country".**

Students in Northern Cyprus and renters in Turkey regularly lose deposits to fake rental listings:
"I'm abroad, send the deposit and I'll ship the keys". RentShield checks a listing in seconds and offers a safe way
to pay the deposit.

One page, no installation: **double-click `index.html`**, or open the Vercel link. TR / EN switch at the top.

## What it does

1. **Check a listing (free):** paste the listing or the chat with the landlord, choose the city and rooms, enter the rent.
   You get a 0–100 risk score, the warning signs found, the phrases marked in the text, and what to do next.
2. **Safe Deposit (3% fee):** the deposit is held by RentShield and released to the landlord only after the renter has
   seen the home and got the keys; otherwise it is refunded.
3. **Verified Listing (₺299 / listing / month):** landlords and agents pay for a badge after title-deed and ID checks.

Payments run in **test mode**: any made-up 16-digit card number works (4000 0000 0000 0002 shows a declined payment),
nothing is sent or stored.

## How the AI works

| Part | Method |
|---|---|
| Warning signs | Pattern matching (regular expressions) for 10 scam signals and 5 trust signals in Turkish and English, each with a weight. The matched phrases are highlighted. |
| "Similarity to scam listings" | A **Naive Bayes text classifier** (the classic spam-filter method), trained in the browser on 24 hand-written example listings (12 scam, 12 genuine). |
| Price anomaly | Rent ÷ area average; under 60% is a strong warning, under 80% a weak one. Area averages are rough examples and editable. |
| Risk score | `0.7 × warning-sign points + 30 × P(scam) + price points − trust points`, capped to 0–100. 0–29 low, 30–59 careful, 60+ high. |

> The training set is small and written by us; in a real product it would be thousands of listings reported by users.
> RentShield is a first check, not a final verdict.

See **`KONUSMA.md`** for the talk (Turkish + English) and likely questions.
