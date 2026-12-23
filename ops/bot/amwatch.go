package main

import (
	"context"
	"fmt"
	"log"
	"time"
)

// Alertmanager reaches Telegram on its own. watchAlerts copies the same alerts to Zalo by polling Alertmanager,
// so its config stays as it is.

func alertKey(a Alert) string {
	return a.Name + "|" + a.Fingerprint + "|" + a.Since.UTC().Format(time.RFC3339)
}

// alertDiff returns the messages for alerts that started or ended since the last poll.
func alertDiff(prev map[string]Alert, now []Alert) (map[string]Alert, []string) {
	next := make(map[string]Alert, len(now))
	var msgs []string
	for _, a := range now {
		k := alertKey(a)
		next[k] = a
		if _, ok := prev[k]; !ok {
			msgs = append(msgs, fmt.Sprintf("🔴 <b>%s</b> (%s)\n%s\n%s", esc(a.Name), esc(a.Severity), esc(a.Summary), esc(a.Description)))
		}
	}
	for k, a := range prev {
		if _, ok := next[k]; !ok {
			msgs = append(msgs, fmt.Sprintf("✅ Hết: <b>%s</b>\n%s", esc(a.Name), esc(a.Summary)))
		}
	}
	return next, msgs
}

func (b *Bot) watchAlerts(ctx context.Context) {
	var seen map[string]Alert
	failing := false
	for ctx.Err() == nil {
		alerts, err := ActiveAlerts(ctx, b.httpc, b.cfg.AMURL)
		if err != nil {
			if !failing {
				log.Printf("amwatch: %v", err)
			}
			failing = true
		} else {
			failing = false
			next, msgs := alertDiff(seen, alerts)
			// shortcut: alerts already firing when the bot starts are not repeated; /alerts lists them.
			if seen != nil {
				for _, m := range msgs {
					b.notifyZalo(ctx, "CẢNH BÁO HỆ THỐNG", m)
				}
			}
			seen = next
		}
		sleep(ctx, 30*time.Second)
	}
}
