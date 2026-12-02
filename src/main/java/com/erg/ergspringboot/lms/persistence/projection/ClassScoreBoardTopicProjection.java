package com.erg.ergspringboot.lms.persistence.projection;

/** A curriculum topic the class studies, in curriculum order (level, then topic). */
public record ClassScoreBoardTopicProjection(String id, String code, String name) {
}
