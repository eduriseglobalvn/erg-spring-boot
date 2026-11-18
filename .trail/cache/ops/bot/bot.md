# ops/bot/bot.go

- Reply · struct · L17-L21 — Reply
- Action · struct · L24-L30 — Action
- Bot · struct · L32-L47 — Bot
- NewBot · function · L69-L85 — func NewBot(cfg Config) *Bot
- Run · method · L87-L108 — func (b *Bot) Run(ctx context.Context)
- notify · method · L110-L117 — func (b *Bot) notify(ctx context.Context, html string)
- handle · method · L119-L176 — func (b *Bot) handle(ctx context.Context, u Update)
- deliver · method · L180-L194 — func (b *Bot) deliver(ctx context.Context, chat int64, r Reply, err error)
- newID · function · L196-L200 — func newID() string
- ask · method · L202-L214 — func (b *Bot) ask(ctx context.Context, user, chat int64, a *Action)
- take · method · L216-L228 — func (b *Bot) take(user int64, id string) *Action
- handleCallback · method · L230-L259 — func (b *Bot) handleCallback(ctx context.Context, cb *Callback)
- confirmWithCode · method · L261-L283 — func (b *Bot) confirmWithCode(ctx context.Context, user, chat int64, code string)
- execute · method · L285-L304 — func (b *Bot) execute(ctx context.Context, user int64, a *Action)
- sleep · function · L306-L311 — func sleep(ctx context.Context, d time.Duration)
