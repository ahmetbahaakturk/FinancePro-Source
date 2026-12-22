package main

import (
	"context"
	"net/http"
	"os"
	"slices"
	"strings"
	"testing"
	"time"
)

func noticeFixture(t *testing.T) messageInput {
	in := messageInput{Rules: []merchantAlias{{"TRENDYOL YEMEK", "expense"}}}
	texts := []string{
		"TRENDYOL YEMEK için kartınıza 185,50 TL harcama yansıdı. Referans A-KLMT. Kalan bakiye 5.000,00 TL.",
		"TRENDYOL YEMEK · 185,50 TL · ödeme tamamlandı. Referans A-KLMT.",
		"Kendi hesaplarınız arasında 240,00 TL aktarıldı. Referans X-UQY.",
		"850,00 TL maaş ödemeniz hesabınıza geçti.",
		"Ada Kahve 185,50 TL tutarındaki kart işleminiz reddedildi.",
		"TRENDYOL YEMEK işyerinde 185,50 TL ayrı bir kart harcaması tamamlandı. Referans B-PQRA.",
	}
	for i, s := range texts {
		channel := "sms"
		if i == 1 || i == 2 {
			channel = "bank_push"
		}
		in.Events = append(in.Events, messageEvent{testUUID(t), 1, channel, 1795000000000 + int64(i)*1000, strings.Repeat("b", 64), s})
	}
	return in
}
func TestPaymentMessageGuards(t *testing.T) {
	in := noticeFixture(t)
	g := messageGroup{Events: []int{1, 2}, Kind: "expense", liveMoney: liveMoney{18550, "TRY"}, AmountQuote: "185,50",
		Merchant: "TRENDYOL YEMEK", Reference: "A-KLMT", Category: "category_dining", Alias: "TRENDYOL YEMEK"}
	sources := in.Events[:2]
	fx := "Kart hareketi 185,50 TRY; kalan döviz bakiyesi 900,00 EUR"
	if printedPayment(fx, liveMoney{18550, "EUR"}) || !printedPayment(fx, liveMoney{18550, "TRY"}) {
		t.Fatal("unrelated balance currency used")
	}
	if !in.valid() || !in.proves(g, sources) {
		t.Fatal("valid payment rejected")
	}
	for _, change := range []func(*messageGroup){
		func(g *messageGroup) { g.Amount = 500000 }, func(g *messageGroup) { g.Currency = "EUR" },
		func(g *messageGroup) { g.Merchant = "invented" }, func(g *messageGroup) { g.Alias = "unseen" },
		func(g *messageGroup) { g.Reference = "B-PQRA" }, func(g *messageGroup) { g.Category = "category_salary" },
	} {
		forged := g
		change(&forged)
		if in.proves(forged, sources) {
			t.Fatal("unsupported booking accepted")
		}
	}
	if !amountMatches("1.345,50", liveMoney{134550, "TRY"}) || !amountMatches("1,345.50", liveMoney{134550, "USD"}) ||
		amountMatches("12,00,000", liveMoney{120000000, "TRY"}) {
		t.Fatal("decimal validation failed")
	}
	if !in.proves(messageGroup{Kind: "expense", liveMoney: g.liveMoney, AmountQuote: g.AmountQuote, Merchant: g.Merchant, Category: g.Category}, sources) {
		t.Fatal("cross-channel match rejected")
	}
}
func TestMessageReceiptBinding(t *testing.T) {
	a, _ := receiptCipher("synthetic-device-a")
	b, _ := receiptCipher("synthetic-device-b")
	aad := []byte("owner/device/batch")
	ciphertext := a.Seal(nil, nil, []byte("booking"), aad)
	if _, err := b.Open(nil, nil, ciphertext, aad); err == nil {
		t.Fatal("wrong device")
	}
	if _, err := a.Open(nil, nil, ciphertext, []byte("other")); err == nil {
		t.Fatal("wrong batch")
	}
	if data, err := a.Open(nil, nil, ciphertext, aad); err != nil || string(data) != "booking" {
		t.Fatal("unreadable result")
	}
}

func TestProviderPaymentNotices(t *testing.T) {
	if os.Getenv("FINANCEPRO_RUN_SYNTHETIC_LIVE") != "1" {
		t.Skip("opt-in fictional provider test")
	}
	in := noticeFixture(t)
	ctx, cancel := context.WithTimeout(context.Background(), 44*time.Second)
	defer cancel()
	d, err := interpretMessages(ctx, &http.Client{Timeout: 44 * time.Second}, os.Getenv("OPENAI_API_KEY"), in)
	if err != nil {
		t.Fatal("provider failed", err)
	}
	d, err = in.checked(d)
	if err != nil {
		t.Fatal(err)
	}
	counts := map[string]int{}
	for _, g := range d.Groups {
		counts[g.Kind]++
		if g.Kind == "expense" && (g.Amount != 18550 || g.Merchant != "TRENDYOL YEMEK" || g.Alias != "TRENDYOL YEMEK") {
			t.Fatal("wrong expense or alias", g)
		}
		if slices.Contains(g.Events, 1) && (!slices.Contains(g.Events, 2) || len(g.Events) != 2) {
			t.Fatal("duplicate pairing", g)
		}
	}
	if counts["income"] != 1 || counts["transfer"] != 1 || counts["expense"] != 2 || counts["ignore"] != 1 {
		t.Fatal("unexpected outcomes", counts)
	}
}
