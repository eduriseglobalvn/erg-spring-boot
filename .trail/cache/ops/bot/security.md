# ops/bot/security.go

- decodeBase32 · function · L17-L19 — func decodeBase32(secret string) ([]byte, error)
- totpCode · function · L22-L31 — func totpCode(key []byte, counter uint64) string
- TOTP · struct · L34-L40 — TOTP
- NewTOTP · function · L42-L48 — func NewTOTP(secret string) *TOTP
- Verify · method · L50-L70 — func (t *TOTP) Verify(code string, now time.Time) error
- Redact · function · L85-L90 — func Redact(s string) string
- Audit · struct · L92-L95 — Audit
- Record · method · L97-L109 — func (a *Audit) Record(user int64, command, result string)
