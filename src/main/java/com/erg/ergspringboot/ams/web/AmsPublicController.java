package com.erg.ergspringboot.ams.web;

import static com.erg.ergspringboot.ams.web.AmsWeb.ok;

import com.erg.ergspringboot.ams.AmsOperations;
import com.erg.ergspringboot.ams.AmsViews.PublicAsset;
import com.erg.ergspringboot.common.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The page a phone opens from a printed QR label without signing in. Minimal data; the token is the capability. */
@RestController
public class AmsPublicController {

    private final AmsOperations ams;

    public AmsPublicController(AmsOperations ams) {
        this.ams = ams;
    }

    @GetMapping(AmsPaths.PUBLIC_QR + "/{token}")
    public ApiResponse<PublicAsset> scan(@PathVariable String token, HttpServletRequest request) {
        return ok("Asset loaded", ams.publicAssetByQr(token), request);
    }
}
