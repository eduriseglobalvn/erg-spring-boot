# src/main/java/com/erg/ergspringboot/controller/profiles/ProfileController.java

- ProfileController · class · L24-L86 — @RestController @RequestMapping("/api/v1/profiles") public class ProfileController
- ProfileController · method · L30-L32 — public ProfileController(ProfileService profileService)
- getProfile · method · L34-L38 — @GetMapping("/{userId}") public ApiResponse<ProfileResponse> getProfile(@PathVariable String userId, HttpServletRequest request)
- getCurrentProfile · method · L40-L43 — @GetMapping("/me") public ApiResponse<ProfileResponse> getCurrentProfile(HttpServletRequest request)
- createProfile · method · L45-L49 — @PostMapping @ResponseStatus(HttpStatus.CREATED) public ApiResponse<ProfileResponse> createProfile(@Valid @RequestBody CreateProfileRequest body, HttpServletRequest request)
- updateProfile · method · L51-L59 — @PutMapping("/{userId}") public ApiResponse<ProfileResponse> updateProfile( @PathVariable String userId, @Valid @RequestBody UpdateProfileRequest body, HttpServletRequest request )
- deleteProfile · method · L61-L66 — @DeleteMapping("/{userId}") public ApiResponse<Void> deleteProfile(@PathVariable String userId, HttpServletRequest request)
- requireOwnProfileOrManage · method · L68-L73 — private void requireOwnProfileOrManage(String userId)
- currentUserId · method · L75-L77 — private String currentUserId()
- ok · method · L79-L81 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- requestId · method · L83-L85 — private String requestId(HttpServletRequest request)
