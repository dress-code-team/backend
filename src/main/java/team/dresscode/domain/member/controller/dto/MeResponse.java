package team.dresscode.domain.member.controller.dto;

public record MeResponse(long userId, String nickname, boolean terminologyEnabled, boolean hasBaseDesign,
        boolean hasHall) {}
