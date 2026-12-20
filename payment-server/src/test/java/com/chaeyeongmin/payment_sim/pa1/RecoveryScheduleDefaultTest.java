package com.chaeyeongmin.payment_sim.pa1;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.PropertySourcesPlaceholdersResolver;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PA1 공개 테스트: 운영 기본값에서 Recovery 스케줄러가 켜진다 (ADR-0021).
 *
 * <p>테스트 설정(src/test/resources)은 스케줄러를 끄므로 컨텍스트 대신
 * main의 application.yml만 읽고, 환경변수 없이 기본값으로 바인딩한다.
 */
class RecoveryScheduleDefaultTest {

    @Test
    void 기본값에서_Recovery_스케줄러가_켜지고_주기는_1분이다() throws IOException {
        Binder binder = mainApplicationYamlBinder();

        assertThat(binder.bind("payment.recovery.schedule.enabled", Boolean.class).get()).isTrue();
        assertThat(binder.bind("payment.recovery.schedule.fixed-delay-ms", Long.class).get()).isEqualTo(60_000L);
    }

    private static Binder mainApplicationYamlBinder() throws IOException {
        List<PropertySource<?>> loaded = new YamlPropertySourceLoader()
                .load("main-application-yml", new ClassPathResource("application.yml"));
        MutablePropertySources sources = new MutablePropertySources();
        loaded.forEach(sources::addLast);
        return new Binder(
                ConfigurationPropertySources.from(sources),
                new PropertySourcesPlaceholdersResolver(sources)
        );
    }
}
