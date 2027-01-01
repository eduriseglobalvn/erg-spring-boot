package com.erg.ergspringboot.authorization.catalog;

/** The products that share this backend. Every switch in the access console belongs to exactly one product. */
public enum Product {
    LMS("Đào tạo (LMS)"),
    CONTENT("Học liệu"),
    HRM("Nhân sự và chấm công"),
    CRM("Tuyển sinh (CRM)"),
    CMS("Website và SEO (CMS)"),
    AMS("Tài sản IT (AMS)"),
    PLATFORM("Nền tảng");

    private final String label;

    Product(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
