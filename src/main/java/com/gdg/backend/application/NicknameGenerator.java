package com.gdg.backend.application;

import com.gdg.backend.domain.UserRepository;
import com.gdg.backend.infra.RandomNicknameGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NicknameGenerator {

    private final UserRepository userRepository;

    public String recommendNickname() {
        RandomNicknameGenerator generator = new RandomNicknameGenerator();

        for (int attempt = 0; attempt < 100; attempt++) {
            String nickname = generator.generateRandomNickname();
            if (!userRepository.existsByNickname(nickname)) {
                return nickname;
            }
        }
        throw new NicknameGenerationException("추천 닉네임을 생성하지 못했습니다.");
    }
}
