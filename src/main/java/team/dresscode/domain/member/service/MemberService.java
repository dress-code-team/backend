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

    /** 보낸 값만 바꾼다. 닉네임은 앞뒤 공백을 지우고 1~20자(코드 포인트)여야 한다. */
    @Transactional
    public UserRepository.Profile update(long userId, String nickname, Boolean terminologyEnabled) {
        var trimmed = nickname == null ? null : stripSpaces(nickname);
        if (trimmed != null
                && (trimmed.isEmpty() || trimmed.codePointCount(0, trimmed.length()) > MAX_NICKNAME_LENGTH)) {
            throw ApiException.badRequest("닉네임은 1~" + MAX_NICKNAME_LENGTH + "자로 입력해 주세요.");
        }
        users.updateProfile(userId, trimmed, terminologyEnabled);
        return users.findProfile(userId);
    }

    /** strip()은 줄바꿈 없는 공백(U+00A0, U+2007, U+202F)을 남겨, 빈 것처럼 보이는 닉네임이 저장된다. */
    private static String stripSpaces(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && isSpace(value.charAt(start))) {
            start++;
        }
        while (end > start && isSpace(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(start, end);
    }

    private static boolean isSpace(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }
}
