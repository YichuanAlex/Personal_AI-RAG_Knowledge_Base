package com.winning.ihs.agentrt.core.interact;

import java.util.List;

/**
 * 问题信息类型 — 对应 TS question/QuestionInfo.ts 1:1。
 *
 * TS QuestionInfo 定义问题信息结构：
 * - question, header, type (choice/select/date/datetime/time/number/textarea)
 * - options, multiple, custom
 * - date/time/number/textarea 约束条件
 */
public class QuestionInfo {
    private String question;                  // 问题文本
    private String header;                    // 问题标题
    private String type = "choice";           // 问题类型：choice | select | date | datetime | time | number | textarea
    private List<QuestionOption> options = List.of(); // 可选项列表
    private Boolean multiple;                 // 是否允许多选
    private Boolean custom;                   // 是否允许自定义答案
    // 日期约束条件
    private String minDate;                   // 最小日期
    private String maxDate;                   // 最大日期
    // 时间约束条件
    private String minTime;                   // 最小时间
    private String maxTime;                   // 最大时间
    // 数值约束条件
    private Double min;                       // 最小值
    private Double max;                       // 最大值
    private Double step;                      // 步长
    private String unit;                      // 单位
    // 文本域约束条件
    private String placeholder;               // 占位提示文本
    private Integer maxLength;                // 最大长度

    public QuestionInfo() { }

    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }
    public String getHeader() { return header; }
    public void setHeader(String header) { this.header = header; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public List<QuestionOption> getOptions() { return options; }
    public void setOptions(List<QuestionOption> options) { this.options = options; }
    public Boolean getMultiple() { return multiple; }
    public void setMultiple(Boolean multiple) { this.multiple = multiple; }
    public Boolean getCustom() { return custom; }
    public void setCustom(Boolean custom) { this.custom = custom; }
    public String getMinDate() { return minDate; }
    public void setMinDate(String minDate) { this.minDate = minDate; }
    public String getMaxDate() { return maxDate; }
    public void setMaxDate(String maxDate) { this.maxDate = maxDate; }
    public String getMinTime() { return minTime; }
    public void setMinTime(String minTime) { this.minTime = minTime; }
    public String getMaxTime() { return maxTime; }
    public void setMaxTime(String maxTime) { this.maxTime = maxTime; }
    public Double getMin() { return min; }
    public void setMin(Double min) { this.min = min; }
    public Double getMax() { return max; }
    public void setMax(Double max) { this.max = max; }
    public Double getStep() { return step; }
    public void setStep(Double step) { this.step = step; }
    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }
    public String getPlaceholder() { return placeholder; }
    public void setPlaceholder(String placeholder) { this.placeholder = placeholder; }
    public Integer getMaxLength() { return maxLength; }
    public void setMaxLength(Integer maxLength) { this.maxLength = maxLength; }
}