package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import org.junit.jupiter.api.*;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * FindController 测试
 */
class FindControllerTest {

    private FindController controller;

    @BeforeEach
    void setUp() {
        controller = new FindController();
    }

    @Nested
    class FindSymbolPlaceholder {

        @Test
        void shouldReturnEmptyListForSymbolSearch() {
            Result<List<Object>> result = controller.findSymbols("test");

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isEmpty();
        }
    }

    @Nested
    class FindFilesStructure {

        @Test
        void controllerShouldBeInstantiable() {
            assertThat(controller).isNotNull();
        }
    }

}