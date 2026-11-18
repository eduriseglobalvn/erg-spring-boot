# src/main/java/com/erg/ergspringboot/lcms/internal/readmodel/LcmsWorkspaceResponseMapper.java

- LcmsWorkspaceResponseMapper · class · L19-L182 — final class LcmsWorkspaceResponseMapper
- LcmsWorkspaceResponseMapper · method · L21-L22 — private LcmsWorkspaceResponseMapper()
- toQuestionPage · method · L24-L73 — static PageResponse<QuestionBankQuestionRowResponse> toQuestionPage( Page<QuestionBankQuestionProjection> questions, Map<String, Long> usageCounts )
- toUserAccessPage · method · L75-L99 — static PageResponse<UserAccessRowResponse> toUserAccessPage( Page<UserAccessRowProjection> users, Map<String, List<EffectivePermissionResponse>> effectivePermissions )
- toQuestionBankOption · method · L101-L111 — static QuestionBankOptionResponse toQuestionBankOption(QuestionBankOptionProjection option, List<String> categoryIds)
- scopeType · method · L113-L115 — private static String scopeType(QuestionBankQuestionProjection question)
- scopeId · method · L117-L119 — private static String scopeId(QuestionBankQuestionProjection question)
- scopeLabel · method · L121-L128 — private static String scopeLabel(QuestionBankQuestionProjection question)
- recommendedCluster · method · L130-L133 — private static String recommendedCluster(QuestionBankQuestionProjection question)
- toQuizOption · method · L135-L153 — static QuestionBankQuizOptionResponse toQuizOption(QuestionBankQuizOptionProjection option)
- durationLabel · method · L155-L158 — private static String durationLabel(int questionCount, String kind)
- sourceMode · method · L160-L162 — private static String sourceMode(String kind)
- cleanStrings · method · L164-L172 — private static List<String> cleanStrings(List<String> values)
- blankToDefault · method · L174-L177 — private static String blankToDefault(String value, String fallback)
- blankToNull · method · L179-L181 — private static String blankToNull(String value)
