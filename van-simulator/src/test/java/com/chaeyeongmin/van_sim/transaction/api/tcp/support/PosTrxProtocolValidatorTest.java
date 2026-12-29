package com.chaeyeongmin.van_sim.transaction.api.tcp.support;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class PosTrxProtocolValidatorTest {
    private final PosTrxProtocolValidator validator = new PosTrxProtocolValidator();

    // 두 모듈의 계약 검증 예시는 동일하게 유지한다.
    @ParameterizedTest
    @ValueSource(strings = {"2301-20261126-0003-0042-01", "0001-20240229-0001-0001-99"})
    void 정상_거래번호를_허용한다(String value) {
        assertThat(!validator.isInvalid(value)).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            " ", "2301-20261126-0003-0042", "2301-20260230-0003-0042-01",
            "2301-20261126-0003-0042-00", "2301-20261126-0003-0042-1",
            " 2301-20261126-0003-0042-01", "2301-20261126-0003-0042-01 "
    })
    void 잘못된_거래번호를_거부한다(String value) {
        assertThat(!validator.isInvalid(value)).isFalse();
    }
}
