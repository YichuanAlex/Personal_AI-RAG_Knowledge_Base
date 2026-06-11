package com.winning.ihs.agentrt.base.server;

import com.winning.ihs.agentrt.base.model.Result;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * 响应解包 Advice：将 Result&lt;T&gt; 包装格式 {code, message, data} 解包为裸 data，
 * 与 TS 版 Hono 后端直接返回裸数据的格式一致。
 * <p>
 * 前端 SessionApi.ts 等代码期望：
 * - GET /session → 返回 [] (裸数组)
 * - POST /session → 返回 {id: "..."} (裸对象)
 * - 而非 Java 的 {code:200, message:"OK", data:{id:"..."}}
 * <p>
 * 对于非 200 的 Result（如 404、500），设置 HTTP status 并返回 {error: message} 格式，
 * 与 GlobalExceptionHandler 的错误格式统一。
 */
@ControllerAdvice
public class UnwrapResultAdvice implements ResponseBodyAdvice<Object> {

    /**
     * 对所有返回类型都生效，在 beforeBodyWrite 中判断是否为 Result 类型并执行解包。
     */
    @Override
    public boolean supports(MethodParameter returnType, Class converterType) {
        // 对所有返回类型都生效，在 beforeBodyWrite 中判断是否为 Result
        return true;
    }

    /**
     * 响应体写入前的解包处理：成功（200）时返回裸 data，失败时设置 HTTP status 并返回 {error: message}。
     */
    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType selectedContentType,
                                  Class converterType, ServerHttpRequest request, ServerHttpResponse response) {
        // 判断响应体是否为 Result 类型
        if (body instanceof Result<?> result) {
            int code = result.getCode();

            if (code == 200) {
                // 成功：返回裸 data
                Object data = result.getData();
                // 如果 data 为 null，返回空对象 {} 防止前端解析出错
                // String 类型需特殊处理，因为 Spring 会把 String 直接写入 response 而不走 JSON converter
                if (data == null) {
                    return new java.util.HashMap<>();
                }
                return data;
            } else {
                // 错误：设置 HTTP status，返回 {error: message}
                if (response instanceof ServletServerHttpResponse servletResponse) {
                    servletResponse.getServletResponse().setStatus(code);
                }
                return java.util.Map.of("error", result.getMessage() != null ? result.getMessage() : "Unknown error");
            }
        }
        // 非 Result 类型（如 ResponseEntity<Void> 204），原样返回
        return body;
    }
}