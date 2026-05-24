package com.winning.ihs.agentrt.base.server;

import com.winning.ihs.agentrt.base.model.Result;

/**
 * Route error handling — mirrors TS RouteErrors.ts 1:1.
 *
 * Static methods for creating standardized error responses:
 * notFound(String msg) → Result
 * badRequest(String msg) → Result
 * unauthorized(String msg) → Result
 */
public class RouteErrors {

    /**
     * Create a 404 Not Found error response — mirrors TS RouteErrors.notFound(msg).
     */
    public static <T> Result<T> notFound(String msg) {
        return Result.error(404, msg);
    }

    /**
     * Create a 400 Bad Request error response — mirrors TS RouteErrors.badRequest(msg).
     */
    public static <T> Result<T> badRequest(String msg) {
        return Result.error(400, msg);
    }

    /**
     * Create a 401 Unauthorized error response — mirrors TS RouteErrors.unauthorized(msg).
     */
    public static <T> Result<T> unauthorized(String msg) {
        return Result.error(401, msg);
    }

    /**
     * Create a 403 Forbidden error response.
     */
    public static <T> Result<T> forbidden(String msg) {
        return Result.error(403, msg);
    }

    /**
     * Create a 500 Internal Server Error response.
     */
    public static <T> Result<T> internalError(String msg) {
        return Result.error(500, msg);
    }
}