package main

import (
	"errors"
	"slices"
)

var errLiveResult = errors.New("model returned an invalid decision")

func hold(ids []string) liveGroup { return liveGroup{EventIDs: ids, Action: "pending", Kind: "none"} }

func groupClues(events []*liveEvent, clue string) bool {
	return slices.ContainsFunc(events, func(e *liveEvent) bool { return slices.Contains(e.Signals.Clues, clue) })
}
func (b liveInput) checked(d liveDecision) (liveDecision, error) {
	if len(d.Groups) == 0 || len(d.Groups) > len(b.Events) {
		return liveDecision{}, errLiveResult
	}
	seen := map[string]bool{}
	for i, g := range d.Groups {
		var events []*liveEvent
		for _, id := range g.EventIDs {
			e := b.event(id)
			if e == nil || seen[id] {
				return liveDecision{}, errLiveResult
			}
			seen[id] = true
			events = append(events, e)
		}
		if len(events) == 0 {
			return liveDecision{}, errLiveResult
		}
		switch g.Action {
		case "pending", "ignore":
			if g.Kind != "none" || g.liveMoney != (liveMoney{}) || g.Target != nil || g.Category != "" {
				return liveDecision{}, errLiveResult
			}
		case "create", "attach", "neutral":
			if !b.supports(g, events) {
				d.Groups[i] = hold(g.EventIDs)
			}
		default:
			return liveDecision{}, errLiveResult
		}
	}
	if len(seen) != len(b.Events) {
		return liveDecision{}, errLiveResult
	}
	return d, nil
}

// Model output proposes financial actions. Creation requires corroborating typed evidence;
// holding an uncertain group must not prevent other independent completed movements from posting.
func (b liveInput) supports(g liveGroup, events []*liveEvent) bool {
	ref := events[0].Signals.Reference
	for _, e := range events {
		if len(e.Signals.Amounts) != 1 || e.Signals.Amounts[0] != g.liveMoney || !slices.Contains(e.Signals.Clues, "completed") ||
			slices.Contains(e.Signals.Clues, "declined") || slices.Contains(e.Signals.Clues, "pending") {
			return false
		}
		if len(events) > 1 && (ref == nil || e.Signals.Reference == nil || *ref != *e.Signals.Reference) {
			return false
		}
	}
	if g.Kind != "transfer" && (groupClues(events, "own") ||
		groupClues(events, "debit") && groupClues(events, "credit") ||
		groupClues(events, "transfer") && !groupClues(events, "salary") && !groupClues(events, "refund") && !groupClues(events, "fee")) {
		return false
	}
	switch g.Kind {
	case "transfer":
		if g.Action == "create" || !groupClues(events, "own") || !groupClues(events, "transfer") {
			return false
		}
	case "income":
		if g.Action == "neutral" || !groupClues(events, "credit") && !groupClues(events, "salary") && !groupClues(events, "refund") || groupClues(events, "own") {
			return false
		}
	case "expense":
		if g.Action == "neutral" || !groupClues(events, "debit") && !groupClues(events, "purchase") && !groupClues(events, "fee") || groupClues(events, "own") {
			return false
		}
	default:
		return false
	}
	if g.Action == "create" {
		categoryOK := g.Category == "category_other" ||
			(g.Kind == "income" && (g.Category == "category_salary" && groupClues(events, "salary") || g.Category == "category_refund" && groupClues(events, "refund")))
		if !categoryOK {
			return false
		}
	} else if g.Category != "" {
		return false
	}

	var target string
	for _, p := range b.Prior {
		sameRef := ref != nil && p.Reference != nil && *ref == *p.Reference
		if p.liveMoney != g.liveMoney {
			if sameRef {
				return false
			}
			continue
		}
		if sameRef {
			if target != "" || p.Kind != g.Kind {
				return false
			}
			target = p.ID
		} else if (ref == nil || p.Reference == nil) && p.Kind == g.Kind && nearby(p.Received, events[0].Received) {
			return false
		}
	}
	// A second ungrouped message could be the same payment. Distinct references allow identical prices.
	for _, e := range b.Events {
		if slices.Contains(g.EventIDs, e.ID) {
			continue
		}
		if slices.Contains(e.Signals.Clues, "declined") || slices.Contains(e.Signals.Clues, "pending") {
			continue
		}
		other := e.Signals.Reference
		if ref != nil && other != nil {
			if *ref == *other {
				return false
			}
			continue
		}
		if slices.Contains(e.Signals.Amounts, g.liveMoney) && nearby(e.Received, events[0].Received) {
			return false
		}
	}
	if g.Action == "attach" {
		return target != "" && g.Target != nil && *g.Target == target
	}
	return target == "" && g.Target == nil
}
func nearby(a, b int64) bool {
	const dayMillis = 24 * 60 * 60 * 1000
	return a-b >= -dayMillis && a-b <= dayMillis
}
