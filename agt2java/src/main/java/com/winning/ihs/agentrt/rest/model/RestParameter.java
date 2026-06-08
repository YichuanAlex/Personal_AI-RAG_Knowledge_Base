package com.winning.ihs.agentrt.rest.model;

/** Swagger 2.x 参数摘要 — 来自 catalog operations[].parameters */
public record RestParameter(
        String name,
        String in,
        boolean required,
        String type,
        String description
) {}
