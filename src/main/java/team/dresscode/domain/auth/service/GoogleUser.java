package team.dresscode.domain.auth.service;

/** name은 ID 토큰에 없으면 null이다. */
public record GoogleUser(String subject, String name) {}
