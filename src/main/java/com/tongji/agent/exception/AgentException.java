package com.tongji.agent.exception;

/** 只允许向前端展示这里定义的业务提示，不透传 SQL、供应商响应和凭证。 */
public class AgentException extends RuntimeException {
    private final int status;
    private final String code;

    public AgentException(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = "AGENT_" + code;
    }

    public int status() { return status; }
    public String code() { return code; }

    public static AgentException invalid() {
        return new AgentException(400, "INVALID_ARGUMENT", "请检查问题、编号和分页参数");
    }

    public static AgentException busy() {
        return new AgentException(409, "SESSION_BUSY", "当前对话正在生成回答，请等待或先停止");
    }

    public static AgentException unavailable() {
        return new AgentException(503, "UNAVAILABLE", "助手服务暂不可用");
    }
}
