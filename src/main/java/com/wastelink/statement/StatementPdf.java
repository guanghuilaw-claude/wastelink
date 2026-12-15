package com.wastelink.statement;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.wastelink.pdf.PdfFonts;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** 对账单 PDF：A4 竖版，内容与网页详情一致 */
@Component
public class StatementPdf {
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.of("Asia/Shanghai"));
    private static final Color LINE = new Color(0xD2, 0xD2, 0xD7);
    private static final Color HEAD = new Color(0xF5, 0xF5, 0xF7);
    private static final Color MUTED = new Color(0x6E, 0x6E, 0x73);

    private final PdfFonts fonts;

    public StatementPdf(PdfFonts fonts) {
        this.fonts = fonts;
    }

    public byte[] render(StatementDtos.StatementView s) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 40, 40, 44, 44);
        PdfWriter.getInstance(doc, out);
        doc.addTitle("对账单 " + s.statementNo());
        doc.addCreator("伟链 WasteLink");
        doc.open();
        Font title = fonts.font(18, Font.BOLD), h = fonts.font(11, Font.BOLD), body = fonts.font(9.5f, Font.NORMAL);
        Font small = fonts.font(8.5f, Font.NORMAL);
        small.setColor(MUTED);

        Paragraph t = new Paragraph("对账单", title);
        t.setAlignment(Element.ALIGN_CENTER);
        doc.add(t);
        Paragraph no = new Paragraph(s.statementNo() + "　·　" + s.statusLabel(), small);
        no.setAlignment(Element.ALIGN_CENTER);
        no.setSpacingAfter(14);
        doc.add(no);

        PdfPTable info = new PdfPTable(new float[]{1, 2.2f, 1, 2.2f});
        info.setWidthPercentage(100);
        kv(info, "合同", s.contractNo() + " " + nz(s.contractName()), body, small);
        kv(info, "对账期间", s.periodStart() + " 至 " + s.periodEnd(), body, small);
        kv(info, "卖方", nz(s.sellerName()), body, small);
        kv(info, "买方", nz(s.buyerName()), body, small);
        kv(info, "卖方确认", time(s.sellerConfirmedAt()), body, small);
        kv(info, "买方确认", time(s.buyerConfirmedAt()), body, small);
        doc.add(info);

        doc.add(section("汇总", h));
        PdfPTable sum = new PdfPTable(4);
        sum.setWidthPercentage(100);
        for (String x : List.of("过磅车数", "总净重（吨）", "已结算金额（元）", "未结算")) {
            sum.addCell(head(x, small));
        }
        sum.addCell(cell(String.valueOf(s.ticketCount()), body, Element.ALIGN_RIGHT));
        sum.addCell(cell(ton(s.totalNetWeight()), body, Element.ALIGN_RIGHT));
        sum.addCell(cell(money(s.settledAmount()), body, Element.ALIGN_RIGHT));
        sum.addCell(cell(s.unsettledCount() + " 车 / " + ton(s.unsettledWeight()) + " 吨", body, Element.ALIGN_RIGHT));
        doc.add(sum);

        List<StatementDtos.LineView> settled = s.lines().stream().filter(StatementDtos.LineView::settled).toList();
        List<StatementDtos.LineView> unsettled = s.lines().stream().filter(l -> !l.settled()).toList();
        if (!settled.isEmpty()) {
            doc.add(section("已结算明细（" + settled.size() + " 车）", h));
            PdfPTable tb = new PdfPTable(new float[]{1.55f, 1.25f, 1.1f, 0.95f, 2.25f, 1.35f, 0.85f, 1.1f});
            tb.setWidthPercentage(100);
            tb.setHeaderRows(1);
            for (String x : List.of("过磅时间", "磅单号", "车牌", "净重(吨)", "结算单", "档位", "单价", "金额(元)")) {
                tb.addCell(head(x, small));
            }
            for (var l : settled) {
                tb.addCell(cell(time(l.weighedAt()), small, Element.ALIGN_LEFT));
                tb.addCell(cell(l.ticketNo(), small, Element.ALIGN_LEFT));
                tb.addCell(cell(nz(l.plateNo()), small, Element.ALIGN_LEFT));
                tb.addCell(cell(ton(l.netWeight()), small, Element.ALIGN_RIGHT));
                tb.addCell(cell(nz(l.settlementNo()), small, Element.ALIGN_LEFT));
                tb.addCell(cell(nz(l.tierLabel()), small, Element.ALIGN_LEFT));
                tb.addCell(cell(money(l.unitPrice()), small, Element.ALIGN_RIGHT));
                tb.addCell(cell(money(l.amount()), small, Element.ALIGN_RIGHT));
            }
            doc.add(tb);
        }
        if (!unsettled.isEmpty()) {
            doc.add(section("未结算明细（" + unsettled.size() + " 车，不计金额）", h));
            PdfPTable tb = new PdfPTable(new float[]{1.7f, 1.8f, 1.2f, 1});
            tb.setWidthPercentage(100);
            tb.setHeaderRows(1);
            for (String x : List.of("过磅时间", "磅单号", "车牌", "净重(吨)")) {
                tb.addCell(head(x, small));
            }
            for (var l : unsettled) {
                tb.addCell(cell(time(l.weighedAt()), small, Element.ALIGN_LEFT));
                tb.addCell(cell(l.ticketNo(), small, Element.ALIGN_LEFT));
                tb.addCell(cell(nz(l.plateNo()), small, Element.ALIGN_LEFT));
                tb.addCell(cell(ton(l.netWeight()), small, Element.ALIGN_RIGHT));
            }
            doc.add(tb);
        }
        if (s.remark() != null) {
            doc.add(section("备注", h));
            doc.add(new Paragraph(s.remark(), body));
        }
        if (s.disputeReason() != null) {
            doc.add(section("对方异议", h));
            doc.add(new Paragraph(s.disputeReason(), body));
        }
        Paragraph foot = new Paragraph("由伟链 WasteLink 根据地磅单和已确认的结算单生成　·　导出时间 "
                + DT.format(Instant.now()), small);
        foot.setSpacingBefore(18);
        foot.setAlignment(Element.ALIGN_CENTER);
        doc.add(foot);
        doc.close();
        return out.toByteArray();
    }

    private static Paragraph section(String text, Font f) {
        Paragraph p = new Paragraph(text, f);
        p.setSpacingBefore(14);
        p.setSpacingAfter(6);
        return p;
    }

    private static void kv(PdfPTable t, String k, String v, Font body, Font small) {
        PdfPCell a = new PdfPCell(new Phrase(k, small));
        PdfPCell b = new PdfPCell(new Phrase(v, body));
        for (PdfPCell c : List.of(a, b)) {
            c.setBorder(Rectangle.NO_BORDER);
            c.setPaddingBottom(5);
        }
        t.addCell(a);
        t.addCell(b);
    }

    private static PdfPCell head(String text, Font f) {
        PdfPCell c = cell(text, f, Element.ALIGN_LEFT);
        c.setBackgroundColor(HEAD);
        return c;
    }

    private static PdfPCell cell(String text, Font f, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text, f));
        c.setHorizontalAlignment(align);
        c.setBorderColor(LINE);
        c.setBorderWidth(0.5f);
        c.setPadding(4);
        return c;
    }

    private static String nz(String s) {
        return s == null ? "—" : s;
    }

    private static String time(Instant i) {
        return i == null ? "—" : DT.format(i);
    }

    private static String ton(BigDecimal b) {
        return b == null ? "—" : b.setScale(3, RoundingMode.HALF_UP).toPlainString();
    }

    private static String money(BigDecimal b) {
        return b == null ? "—" : String.format("%,.2f", b.setScale(2, RoundingMode.HALF_UP));
    }
}
