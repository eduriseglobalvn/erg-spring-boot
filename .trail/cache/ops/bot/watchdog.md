# ops/bot/watchdog.go

- svcState · struct · L11-L16 — svcState
- watchdog · method · L25-L39 — func (b *Bot) watchdog(ctx context.Context)
- watchOnce · method · L42-L80 — func (b *Bot) watchOnce(ctx context.Context, list []Container, states map[string]*svcState, now time.Time, first bool) []string
- autoRestart · method · L82-L111 — func (b *Bot) autoRestart(ctx context.Context, c Container, st *svcState, now time.Time) []string
- dailyReport · method · L113-L136 — func (b *Bot) dailyReport(ctx context.Context)
