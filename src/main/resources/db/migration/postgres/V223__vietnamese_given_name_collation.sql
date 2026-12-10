-- Vietnamese name order for paged student lists (StudentRepository.GIVEN_NAME_ORDER): ICU primary strength, so
-- accents and case are ignored like the web app's Intl.Collator("vi", { sensitivity: "base" }); a/ă/â, đ stay distinct letters.
CREATE COLLATION IF NOT EXISTS vi_base (provider = icu, locale = 'vi-u-ks-level1', deterministic = false);
