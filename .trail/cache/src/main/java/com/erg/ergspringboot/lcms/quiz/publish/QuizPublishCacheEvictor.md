# src/main/java/com/erg/ergspringboot/lcms/quiz/publish/QuizPublishCacheEvictor.java

- QuizPublishCacheEvictor · class · L9-L44 — final class QuizPublishCacheEvictor
- QuizPublishCacheEvictor · method · L13-L15 — QuizPublishCacheEvictor(CacheManager cacheManager)
- evictQuizCachesAfterCommit · method · L17-L36 — void evictQuizCachesAfterCommit(String tenantId, String quizId)
- {anonymous} · class · L30-L35 — new TransactionSynchronization()
- afterCommit · method · L31-L34 — @Override public void afterCommit()
- evictAll · method · L38-L43 — private void evictAll(String cacheName)
