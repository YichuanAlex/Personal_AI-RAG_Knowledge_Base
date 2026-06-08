package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import org.junit.jupiter.api.*;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * FileController 测试
 */
class FileControllerTest {

    private FileController controller;

    @BeforeEach
    void setUp() {
        controller = new FileController();
    }

    @Nested
    class ControllerInstantiation {

        @Test
        void controllerShouldBeInstantiable() {
            assertThat(controller).isNotNull();
        }
    }

    @Nested
    class FileStatusRequiresGit {

        @Test
        void shouldReturnResultEvenWithoutGit() {
            // git 不可用时返回空列表而非异常
            Result<List<Map<String, Object>>> result = controller.fileStatus(null);
            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isNotNull();
        }
    }

}