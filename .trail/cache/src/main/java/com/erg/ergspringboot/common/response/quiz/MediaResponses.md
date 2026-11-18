# src/main/java/com/erg/ergspringboot/common/response/quiz/MediaResponses.java

- MediaResponses · class · L7-L35 — public final class MediaResponses
- MediaResponses · method · L9-L10 — private MediaResponses()
- MediaPresignResponse · struct · L12-L26 — public record MediaPresignResponse( boolean deduped, String mediaId, String url, String uploadUrl, String storageKey )
- deduped · method · L19-L21 — public static MediaPresignResponse deduped(String mediaId, String url)
- upload · method · L23-L25 — public static MediaPresignResponse upload(String mediaId, String uploadUrl, String storageKey)
- MediaCommitResponse · struct · L28-L34 — public record MediaCommitResponse( String mediaId, String url, Integer width, Integer height )
