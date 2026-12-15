package com.wastelink.ai;

/** AI 的用途。每种用途由平台管理员选定一个模型。 */
public enum AiFeature {
    REPORT_WRITING("报告分析文字", "周报、月报、季报里的文字分析。报告里的数字由系统计算，模型只写说明。", false),
    REPORT_OCR("检测报告识别", "从检测报告照片读出热值和含水率，由人确认后填入。需要能看图片的模型。", true);

    private final String label;
    private final String description;
    private final boolean needsVision;

    AiFeature(String label, String description, boolean needsVision) {
        this.label = label;
        this.description = description;
        this.needsVision = needsVision;
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }

    public boolean needsVision() {
        return needsVision;
    }
}
