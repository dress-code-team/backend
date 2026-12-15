package team.dresscode.domain.hall.service;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import team.dresscode.common.response.ApiException;
import team.dresscode.common.response.ErrorCode;
import team.dresscode.domain.hall.repository.HallRepository;
import team.dresscode.domain.member.service.MemberLock;

@Service
public class HallService {
    private static final int MAX_NAME_LENGTH = 100;

    private final HallRepository halls;
    private final MemberLock members;

    HallService(HallRepository halls, MemberLock members) {
        this.halls = halls;
        this.members = members;
    }

    /** 이름이 없거나 공백뿐이면 비워 둔다. 탈퇴가 먼저 끝났으면 저장하지 않고 401 AUTH4012를 낸다. */
    @Transactional
    public HallRepository.Hall save(long userId, String mood, String size, String name) {
        if (!members.hold(userId)) {
            throw new ApiException(ErrorCode.AUTH4012);
        }
        var trimmed = name == null || name.isBlank() ? null : name.strip();
        if (trimmed != null && trimmed.codePointCount(0, trimmed.length()) > MAX_NAME_LENGTH) {
            throw ApiException.badRequest("웨딩홀 이름은 " + MAX_NAME_LENGTH + "자 이내로 입력해 주세요.");
        }
        var hall = new HallRepository.Hall(userId, mood, size, trimmed);
        halls.save(hall);
        return hall;
    }

    public Optional<HallRepository.Hall> find(long userId) {
        return halls.findByUserId(userId);
    }
}
