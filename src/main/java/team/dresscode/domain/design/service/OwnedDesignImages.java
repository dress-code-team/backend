package team.dresscode.domain.design.service;

import java.util.List;

import org.springframework.stereotype.Service;
import team.dresscode.domain.design.repository.DressDesignRepository;

@Service
public class OwnedDesignImages {
    private final DressDesignRepository designs;

    OwnedDesignImages(DressDesignRepository designs) {
        this.designs = designs;
    }

    public List<String> keys(long userId) {
        return designs.findImageKeysByOwner(userId);
    }
}
