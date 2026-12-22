package main

import (
	"encoding/json"
	"regexp"
	"slices"
	"strconv"
	"strings"
	"unicode"
	"unicode/utf8"

	"golang.org/x/text/currency"
)

type messageEvent struct {
	ID       string `json:"id"`
	Revision int64  `json:"revision"`
	Channel  string `json:"channel"`
	Received int64  `json:"received_at_ms"`
	Source   string `json:"source_id"`
	Message  string `json:"message"`
}
type merchantAlias struct {
	Alias string `json:"alias"`
	Kind  string `json:"kind"`
}
type messagePrior struct {
	ID   string `json:"id,omitempty"`
	Kind string `json:"kind"`
	liveMoney
	Received int64  `json:"received_at_ms"`
	Merchant string `json:"merchant"`
	Channel  string `json:"channel"`
}
type messageInput struct {
	Prior  []messagePrior  `json:"prior"`
	Events []messageEvent  `json:"events"`
	Rules  []merchantAlias `json:"rules"`
}
type messageGroup struct {
	Prior  int    `json:"prior"`
	Target string `json:"target,omitempty"`
	Events []int  `json:"events"`
	Kind   string `json:"kind"`
	liveMoney
	AmountQuote string `json:"amount_quote"`
	Merchant    string `json:"merchant"`
	Reference   string `json:"reference"`
	Category    string `json:"category"`
	Alias       string `json:"matched_alias"`
}
type messageDecision struct {
	Groups []messageGroup `json:"groups"`
}

func shortLabel(s string) bool {
	return utf8.RuneCountInString(s) <= 96 && strings.TrimSpace(s) == s && strings.IndexFunc(s, unicode.IsControl) < 0
}

func (in messageInput) valid() bool {
	if len(in.Events) < 1 || len(in.Events) > maxLiveEvents || in.Rules == nil || len(in.Rules) > 32 {
		return false
	}
	seen := map[string]bool{}
	for _, e := range in.Events {
		if !validID(e.ID) || seen[e.ID] || e.Revision < 1 || e.Revision > 1<<31-1 || !validDigest(e.Source) || !validMoment(e.Received) ||
			(e.Channel != "sms" && e.Channel != "bank_push") || len(e.Message) > 8192 || strings.TrimSpace(e.Message) == "" {
			return false
		}
		seen[e.ID] = true
	}
	if len(in.Prior) > 12 {
		return false
	}
	for _, p := range in.Prior {
		if !validID(p.ID) || seen[p.ID] || !validMoney(p.liveMoney) || !shortLabel(p.Merchant) || p.Merchant == "" || !validMoment(p.Received) || (p.Channel != "sms" && p.Channel != "bank_push") || (p.Kind != "income" && p.Kind != "expense") {
			return false
		}
		seen[p.ID] = true
	}
	for _, r := range in.Rules {
		if !shortLabel(r.Alias) || r.Alias == "" || (r.Kind != "income" && r.Kind != "expense") {
			return false
		}
	}
	return true
}

var paymentCategories = func() map[string][]string {
	var c map[string][]string
	if err := json.Unmarshal(messageCategories, &c); err != nil {
		panic(err)
	}
	return c
}()
var currencyNames = map[string][]string{
	"TRY": {"tl", "₺", "lira", "liradır"}, "USD": {"$", "dolar", "dollar", "dollars"},
	"EUR": {"€", "euro", "euros", "avro"}, "GBP": {"£", "pound", "pounds", "sterlin"},
	"JPY": {"¥", "yen"}, "INR": {"₹", "rupee"}, "RUB": {"₽", "ruble"},
}

// Tie the selected amount to its printed currency when a notice includes FX or a balance in another currency.
func printedPayment(text string, money liveMoney) bool {
	terms := append([]string{strings.ToLower(money.Currency)}, currencyNames[money.Currency]...)
	for _, at := range printedNumber.FindAllStringIndex(text, -1) {
		if !amountMatches(text[at[0]:at[1]], money) {
			continue
		}
		left := strings.TrimRightFunc(strings.ToLower(text[:at[0]]), unicode.IsSpace)
		right := strings.TrimLeftFunc(strings.ToLower(text[at[1]:]), unicode.IsSpace)
		for _, term := range terms {
			if before, ok := strings.CutSuffix(left, term); ok {
				c, _ := utf8.DecodeLastRuneInString(before)
				first, _ := utf8.DecodeRuneInString(term)
				if !unicode.IsLetter(first) || !unicode.IsLetter(c) {
					return true
				}
			}
			if after, ok := strings.CutPrefix(right, term); ok {
				c, _ := utf8.DecodeRuneInString(after)
				last, _ := utf8.DecodeLastRuneInString(term)
				if !unicode.IsLetter(last) || !unicode.IsLetter(c) {
					return true
				}
			}
		}
	}
	return false
}

var printedNumber = regexp.MustCompile(`[0-9]+(?:[,.][0-9]+)*`)

// A model selects the printed amount. Check the arithmetic using integer minor units.
func amountMatches(s string, m liveMoney) bool {
	unit, err := currency.ParseISO(m.Currency)
	if err != nil || len(s) > 24 {
		return false
	}
	scale, _ := currency.Standard.Rounding(unit)
	for _, sep := range []string{".", ","} {
		integer, fraction, decimal := strings.Cut(s, sep)
		if decimal && (len(fraction) > scale || fraction == "" || strings.IndexAny(fraction, ".,") >= 0) {
			continue
		}
		group := ","
		if sep == "," {
			group = "."
		}
		parts := strings.Split(integer, group)
		if len(parts) > 1 && (len(parts[0]) < 1 || len(parts[0]) > 3 || slices.ContainsFunc(parts[1:], func(v string) bool { return len(v) != 3 })) {
			continue
		}
		digits := strings.Join(parts, "") + fraction + strings.Repeat("0", scale-len(fraction))
		n, err := strconv.ParseInt(digits, 10, 64)
		if err == nil && n == m.Amount {
			return true
		}
	}
	return false
}

func (in messageInput) checked(d messageDecision) (messageDecision, error) {
	if len(d.Groups) == 0 || len(d.Groups) > len(in.Events) {
		return messageDecision{}, errLiveResult
	}
	seen := make([]bool, len(in.Events))
	for i, g := range d.Groups {
		if len(g.Events) == 0 {
			return messageDecision{}, errLiveResult
		}
		var sources []messageEvent
		for _, idx := range g.Events {
			if idx < 1 || idx > len(seen) || seen[idx-1] {
				return messageDecision{}, errLiveResult
			}
			seen[idx-1] = true
			sources = append(sources, in.Events[idx-1])
		}
		if g.Kind == "pending" || g.Kind == "ignore" {
			d.Groups[i] = messageGroup{Events: g.Events, Kind: g.Kind}
			continue
		}
		if g.Target != "" {
			return messageDecision{}, errLiveResult
		}
		if g.Prior != 0 {
			if g.Prior < 1 || g.Prior > len(in.Prior) || len(sources) != 1 {
				d.Groups[i] = messageGroup{Events: g.Events, Kind: "pending"}
				continue
			}
			prior := in.Prior[g.Prior-1]
			dt := sources[0].Received - prior.Received
			if prior.Kind != g.Kind || prior.liveMoney != g.liveMoney || !strings.EqualFold(prior.Merchant, g.Merchant) || prior.Channel == sources[0].Channel || dt < -600000 || dt > 600000 {
				d.Groups[i] = messageGroup{Events: g.Events, Kind: "pending"}
				continue
			}
			d.Groups[i].Target = prior.ID
		}
		if !in.proves(g, sources) {
			d.Groups[i] = messageGroup{Events: g.Events, Kind: "pending"}
		}
	}
	if slices.Contains(seen, false) {
		return messageDecision{}, errLiveResult
	}
	return d, nil
}

func (in messageInput) proves(g messageGroup, sources []messageEvent) bool {
	if !validMoney(g.liveMoney) || !amountMatches(g.AmountQuote, g.liveMoney) || !shortLabel(g.Merchant) || !shortLabel(g.Reference) || !shortLabel(g.Alias) {
		return false
	}
	if g.Reference != "" && (len(g.Reference) < 3 || strings.EqualFold(g.Reference, g.Currency) || g.Reference == g.AmountQuote ||
		strings.EqualFold(g.Reference, g.Merchant) || g.Reference == "[account]" || strings.EqualFold(g.Reference, "ref")) {
		return false
	}
	if g.Kind == "transfer" {
		if g.Category != "" || g.Alias != "" {
			return false
		}
	} else if !slices.Contains(paymentCategories[g.Kind], g.Category) {
		return false
	}
	if g.Alias != "" && (g.Merchant == "" || !slices.Contains(in.Rules, merchantAlias{g.Alias, g.Kind})) {
		return false
	}
	exactAmount, merchantFound, currencyFound := false, g.Merchant == "", false
	for _, e := range sources {
		currencyFound = currencyFound || printedPayment(e.Message, g.liveMoney)
		nums := printedNumber.FindAllString(e.Message, -1)
		if !slices.ContainsFunc(nums, func(s string) bool { return amountMatches(s, g.liveMoney) }) {
			return false
		}
		exactAmount = exactAmount || slices.Contains(nums, g.AmountQuote)
		merchantFound = merchantFound || strings.Contains(e.Message, g.Merchant)
		if g.Reference != "" && !strings.Contains(e.Message, g.Reference) {
			return false
		}
	}
	if len(sources) > 1 && g.Reference == "" {
		if len(sources) != 2 || sources[0].Channel == sources[1].Channel || g.Merchant == "" {
			return false
		}
		delta := sources[0].Received - sources[1].Received
		if delta < -600000 || delta > 600000 {
			return false
		}
		for _, e := range sources {
			if !strings.Contains(strings.ToLower(e.Message), strings.ToLower(g.Merchant)) {
				return false
			}
		}
	}
	return exactAmount && merchantFound && currencyFound
}
