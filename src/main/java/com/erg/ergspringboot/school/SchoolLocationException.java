package com.erg.ergspringboot.school;

import com.erg.ergspringboot.exception.ApiException;
import org.springframework.http.HttpStatus;

/** A school location the form has to fix or reload; {@code code} is stable. */
public class SchoolLocationException extends ApiException {

    public SchoolLocationException(HttpStatus status, String code, String messageVi) {
        super(status, code, status.getReasonPhrase(), messageVi);
    }
}
