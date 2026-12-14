package team.dresscode.domain.member.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import team.dresscode.common.response.ApiException;
import team.dresscode.domain.design.service.LatestBaseDesign;
import team.dresscode.domain.hall.service.HallService;
import team.dresscode.domain.member.repository.UserRepository;

@Service
public class MemberService {
    private static final int MAX_NICKNAME_LENGTH = 20;

    public record Me(String nickname, boolean terminologyEnabled, boolean hasBaseDesign, boolean hasHall) {}

    private final UserRepository users;
    private final LatestBaseDesign baseDesign;
    private final HallService halls;

    MemberService(UserRepository users, LatestBaseDesign baseDesign, HallService halls) {
        this.users = users;
        this.baseDesign = baseDesign;
        this.halls = halls;
    }

    @Transactional(readOnly = true)
    public Me me(long userId) {
        var profile = users.findProfile(userId);
        // hasBaseDesign은 로그인 응답과 같은 기준이다.
        return new Me(profile.nickname(), profile.terminologyEnabled(), baseDesign.existsForUser(userId),
                halls.find(userId).isPresent());
    }

    /** 보낸 값만 바꾼다. 닉네임은 앞뒤 공백을 지우고 보이는 1~20자(코드 포인트)여야 하며 줄바꿈은 받지 않는다. */
    @Transactional
    public UserRepository.Profile update(long userId, String nickname, Boolean terminologyEnabled) {
        var trimmed = nickname == null ? null : trimEdges(nickname);
        if (trimmed != null) {
            validateNickname(trimmed);
        }
        users.updateProfile(userId, trimmed, terminologyEnabled);
        return users.findProfile(userId);
    }

    private static void validateNickname(String nickname) {
        if (nickname.codePoints().anyMatch(MemberService::isLineBreakOrControl)) {
            throw ApiException.badRequest("닉네임에는 줄바꿈이나 제어 문자를 쓸 수 없습니다.");
        }
        // 서식 문자만 남으면 화면에서 빈 이름으로 보인다.
        if (nickname.codePoints().allMatch(c -> Character.getType(c) == Character.FORMAT || isSpace(c))
                || nickname.codePointCount(0, nickname.length()) > MAX_NICKNAME_LENGTH) {
            throw ApiException.badRequest("닉네임은 1~" + MAX_NICKNAME_LENGTH + "자로 입력해 주세요.");
        }
    }

    /**
     * 앞뒤의 공백과 폭 없는 문자를 지운다. strip()은 줄바꿈 없는 공백을 남긴다.
     * 다른 서식 문자는 조합 이모지(U+200D 등)를 이루므로 지우지 않는다.
     */
    private static String trimEdges(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && isTrimmed(value.charAt(start))) {
            start++;
        }
        while (end > start && isTrimmed(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(start, end);
    }

    private static boolean isTrimmed(char c) {
        // U+200B 폭 없는 공백, U+2060 단어 결합자, U+FEFF 폭 없는 줄바꿈 없는 공백
        return isSpace(c) || c == 0x200B || c == 0x2060 || c == 0xFEFF;
    }

    private static boolean isSpace(int c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }

    private static boolean isLineBreakOrControl(int c) {
        int type = Character.getType(c);
        return type == Character.CONTROL || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR;
    }
}
