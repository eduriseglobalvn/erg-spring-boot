package com.erg.ergspringboot.ams;

import com.erg.ergspringboot.exception.ApiException;
import org.springframework.http.HttpStatus;

/** Business rejection with a stable code (e.g. AMS_SERIAL_DUPLICATE) and a Vietnamese message. */
public class AmsException extends ApiException {

    public AmsException(HttpStatus status, String code, String messageVi) {
        super(status, code, status.getReasonPhrase(), messageVi);
    }

    public static AmsException notFound(String code, String messageVi) {
        return new AmsException(HttpStatus.NOT_FOUND, code, messageVi);
    }

    public static AmsException invalid(String messageVi) {
        return new AmsException(HttpStatus.BAD_REQUEST, "AMS_INVALID_VALUE", messageVi);
    }

    public static AmsException conflict(String code, String messageVi) {
        return new AmsException(HttpStatus.CONFLICT, code, messageVi);
    }
}
