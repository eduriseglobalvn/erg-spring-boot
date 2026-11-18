# src/test/java/com/erg/ergspringboot/auth/AccountVerificationServiceTest.java

- AccountVerificationServiceTest · class · L26-L129 — @ExtendWith(MockitoExtension.class) class AccountVerificationServiceTest
- setUp · method · L37-L42 — @BeforeEach void setUp()
- recoveryChallengeStoresOnlyHashedOtpAndVerificationConsumesIt · method · L44-L74 — @Test void recoveryChallengeStoresOnlyHashedOtpAndVerificationConsumesIt()
- recoveryChallengeRejectsEmailAlreadyUsedByAnotherAccount · method · L76-L88 — @Test void recoveryChallengeRejectsEmailAlreadyUsedByAnotherAccount()
- googleSelfVerificationStillRejectsAddressUsedAsAnotherAccountsRecoveryEmail · method · L90-L104 — @Test void googleSelfVerificationStillRejectsAddressUsedAsAnotherAccountsRecoveryEmail()
- nonGoogleAccountCannotUsePrimaryEmailAsRecoveryEmail · method · L106-L116 — @Test void nonGoogleAccountCannotUsePrimaryEmailAsRecoveryEmail()
- user · method · L118-L128 — private User user()
