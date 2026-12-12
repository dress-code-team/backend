package team.dresscode.domain.auth.controller.dto;

public record LoginResponse(String accessToken, String refreshToken, boolean isNewUser, User user,
        boolean hasBaseDesign) {
    public record User(long userId, String nickname) {}
}
