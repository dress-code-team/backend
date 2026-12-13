package team.dresscode.domain.hall.service;

import java.util.Optional;

import org.springframework.stereotype.Service;

import team.dresscode.common.response.ApiException;
import team.dresscode.common.response.ErrorCode;
import team.dresscode.domain.hall.repository.HallRepository;

@Service
public class HallService {
    private static final int MAX_NAME_LENGTH = 100;

    private final HallRepository halls;

    HallService(HallRepository halls) {
        this.halls = halls;
    }

    /** 이름이 없거나 공백뿐이면 비워 둔다. */
    public HallRepository.Hall save(long userId, String mood, String size, String name) {
        var trimmed = name == null || name.isBlank() ? null : name.strip();
        if (trimmed != null && trimmed.codePointCount(0, trimmed.length()) > MAX_NAME_LENGTH) {
            throw new ApiException(ErrorCode.COMMON400);
        }
        var hall = new HallRepository.Hall(userId, mood, size, trimmed);
        halls.save(hall);
        return hall;
    }

    public Optional<HallRepository.Hall> find(long userId) {
        return halls.findByUserId(userId);
    }
}
