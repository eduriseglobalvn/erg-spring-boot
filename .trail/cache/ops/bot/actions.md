# ops/bot/actions.go

- actRestart · method · L13-L32 — func (b *Bot) actRestart(ctx context.Context, args []string) (*Action, error)
- actBackup · method · L34-L44 — func (b *Bot) actBackup(_ context.Context, _ []string) (*Action, error)
- readImages · function · L49-L59 — func readImages(env string) (current, rollback string)
- swapImages · function · L62-L70 — func swapImages(env string) string
- actRollback · method · L72-L107 — func (b *Bot) actRollback(ctx context.Context, _ []string) (*Action, error)
- compose · method · L109-L115 — func (b *Bot) compose(ctx context.Context, args ...string) (string, error)
- actPrune · method · L117-L127 — func (b *Bot) actPrune(_ context.Context, _ []string) (*Action, error)
- lastLines · function · L129-L135 — func lastLines(s string, n int) string
