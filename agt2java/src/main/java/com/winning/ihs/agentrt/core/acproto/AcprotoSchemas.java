package com.winning.ihs.agentrt.core.acproto;


/**
 * Schema types for Agent Client Protocol — mirrors TS agent/acproto/AcprotoSchemas.ts 1:1.
 */
public class AcprotoSchemas {

    /** ACP 请求类型 */
    public static class AcprotoRequest {
        private String type; // 请求类型
        private Object payload; // 请求载荷

        public AcprotoRequest() { }

        public String getType() { return this.type; }
        public void setType(String type) { this.type = type; }
        public Object getPayload() { return this.payload; }
        public void setPayload(Object payload) { this.payload = payload; }

        public static AcprotoRequestBuilder builder() { return new AcprotoRequestBuilder(); }
    }

    /** ACP 请求构建器 */
    public static class AcprotoRequestBuilder {
        private String type; // 请求类型
        private Object payload; // 请求载荷

        public AcprotoRequestBuilder type(String type) { this.type = type; return this; }
        public AcprotoRequestBuilder payload(Object payload) { this.payload = payload; return this; }
        public AcprotoRequest build() { return new AcprotoRequest(); }
    }

    /** ACP 响应类型 */
    public static class AcprotoResponse {
        private String type; // 响应类型
        private Object payload; // 响应载荷
        private String error; // 错误信息

        public AcprotoResponse() { }

        public String getType() { return this.type; }
        public void setType(String type) { this.type = type; }
        public Object getPayload() { return this.payload; }
        public void setPayload(Object payload) { this.payload = payload; }
        public String getError() { return this.error; }
        public void setError(String error) { this.error = error; }

        public static AcprotoResponseBuilder builder() { return new AcprotoResponseBuilder(); }
    }

    /** ACP 响应构建器 */
    public static class AcprotoResponseBuilder {
        private String type; // 响应类型
        private Object payload; // 响应载荷
        private String error; // 错误信息

        public AcprotoResponseBuilder type(String type) { this.type = type; return this; }
        public AcprotoResponseBuilder payload(Object payload) { this.payload = payload; return this; }
        public AcprotoResponseBuilder error(String error) { this.error = error; return this; }
        public AcprotoResponse build() {
            AcprotoResponse resp = new AcprotoResponse();
            resp.setType(type);
            resp.setPayload(payload);
            resp.setError(error);
            return resp;
        }
    }

    /** ACP 事件类型 */
    public static class AcprotoEvent {
        private String type; // 事件类型
        private Object data; // 事件数据

        public AcprotoEvent() { }

        public AcprotoEvent(String type, Object data) {
            this.type = type;
            this.data = data;
        }

        public String getType() { return this.type; }
        public void setType(String type) { this.type = type; }
        public Object getData() { return this.data; }
        public void setData(Object data) { this.data = data; }
    }
}