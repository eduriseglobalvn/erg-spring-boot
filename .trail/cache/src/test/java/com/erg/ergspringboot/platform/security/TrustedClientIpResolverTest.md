# src/test/java/com/erg/ergspringboot/platform/security/TrustedClientIpResolverTest.java

- TrustedClientIpResolverTest · class · L8-L58 — class TrustedClientIpResolverTest
- ignoresSpoofedForwardingHeadersFromUntrustedPeer · method · L10-L17 — @Test void ignoresSpoofedForwardingHeadersFromUntrustedPeer()
- walksTrustedProxyChainFromRightToLeft · method · L19-L25 — @Test void walksTrustedProxyChainFromRightToLeft()
- rejectsMalformedForwardedChainInsteadOfPartiallyTrustingIt · method · L27-L33 — @Test void rejectsMalformedForwardedChainInsteadOfPartiallyTrustingIt()
- supportsIpv6TrustedProxyAndClient · method · L35-L41 — @Test void supportsIpv6TrustedProxyAndClient()
- unparsablePeerKeepsItsOwnIdentityInsteadOfSharedUnknownBucket · method · L43-L50 — @Test void unparsablePeerKeepsItsOwnIdentityInsteadOfSharedUnknownBucket()
- request · method · L52-L57 — private MockHttpServletRequest request(String remoteAddress, String forwardedFor)
