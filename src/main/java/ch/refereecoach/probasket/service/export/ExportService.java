package ch.refereecoach.probasket.service.export;

import ch.refereecoach.probasket.common.CategoryType;
import ch.refereecoach.probasket.common.CriteriaState;
import ch.refereecoach.probasket.common.CriteriaType;
import ch.refereecoach.probasket.common.Rank;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.jooq.DSLContext;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static ch.refereecoach.probasket.common.CategoryType.POINTS_TO_IMPROVE;
import static ch.refereecoach.probasket.common.CategoryType.POINTS_TO_KEEP;
import static ch.refereecoach.probasket.jooq.Tables.REPORT_COMMENT;
import static ch.refereecoach.probasket.jooq.Tables.REPORT_CRITERIA;
import static ch.refereecoach.probasket.jooq.tables.Report.REPORT;
import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.toMap;
import static org.apache.commons.lang3.StringUtils.truncate;
import static org.apache.poi.ss.SpreadsheetVersion.EXCEL2007;
import static org.apache.poi.ss.usermodel.DateUtil.getExcelDate;
import static org.jooq.Records.mapping;
import static org.jooq.impl.DSL.multiset;
import static org.jooq.impl.DSL.select;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExportService {

    private static final int COMMENT_COLUMN_WIDTH = 60 * 256; // unit is 1/256th of a character

    private final DSLContext jooqDsl;

    public void export(OutputStream out, LocalDate from, LocalDate to) throws IOException {
        try (var wb = new XSSFWorkbook()) {
            var sheet = wb.createSheet();
            wb.setSheetName(0, "Export");

            var creationHelper = wb.getCreationHelper();
            var dateCellStyle = wb.createCellStyle();
            dateCellStyle.setDataFormat(creationHelper.createDataFormat().getFormat("dd.MM.yyyy"));
            var commentCellStyle = wb.createCellStyle();
            commentCellStyle.setWrapText(true);

            var rowIndex = 0;
            var headerRow = sheet.createRow(rowIndex++);

            var gameSummaries = findForExport(from, to);
            var categoryTypes = gameSummaries.stream()
                                             .flatMap(it -> it.scoresPerType().keySet().stream())
                                             .filter(CategoryType::isScoreRequired)
                                             .distinct().sorted().toList();

            var columnIndex = 0;
            headerRow.createCell(columnIndex++).setCellValue("Date");
            headerRow.createCell(columnIndex++).setCellValue("Game Number");
            headerRow.createCell(columnIndex++).setCellValue("Competition");
            headerRow.createCell(columnIndex++).setCellValue("Teams");
            headerRow.createCell(columnIndex++).setCellValue("Coach");
            headerRow.createCell(columnIndex++).setCellValue("Referee");
            headerRow.createCell(columnIndex++).setCellValue("Rank");
            headerRow.createCell(columnIndex++).setCellValue("Internal");
            headerRow.createCell(columnIndex++).setCellValue("Overall Score");
            for (var categoryType : categoryTypes) {
                headerRow.createCell(columnIndex++).setCellValue(categoryType.getShortDescription());
            }
            headerRow.createCell(columnIndex++).setCellValue(POINTS_TO_KEEP.getShortDescription());
            var keepCommentColumnIndex = columnIndex++;
            headerRow.createCell(keepCommentColumnIndex).setCellValue(POINTS_TO_KEEP.getShortDescription() + " Comment");
            headerRow.createCell(columnIndex++).setCellValue(POINTS_TO_IMPROVE.getShortDescription());
            var improveCommentColumnIndex = columnIndex++;
            headerRow.createCell(improveCommentColumnIndex).setCellValue(POINTS_TO_IMPROVE.getShortDescription() + " Comment");

            for (var gameSummary : gameSummaries) {
                var row = sheet.createRow(rowIndex++);
                columnIndex = 0;

                var dateCell = row.createCell(columnIndex++);
                dateCell.setCellValue(getExcelDate(gameSummary.date()));
                dateCell.setCellStyle(dateCellStyle);

                row.createCell(columnIndex++).setCellValue(gameSummary.gameNumber());
                row.createCell(columnIndex++).setCellValue(gameSummary.competition());
                row.createCell(columnIndex++).setCellValue(gameSummary.teams());
                row.createCell(columnIndex++).setCellValue(gameSummary.coach());
                row.createCell(columnIndex++).setCellValue(gameSummary.referee());
                row.createCell(columnIndex++).setCellValue(gameSummary.refereeRank());
                row.createCell(columnIndex++).setCellValue(gameSummary.internal() ? "x" : "");
                row.createCell(columnIndex++).setCellValue(gameSummary.overallScore().doubleValue());

                for (var categoryType : categoryTypes) {
                    var cell = row.createCell(columnIndex++);
                    if (gameSummary.scoresPerType().containsKey(categoryType)) {
                        cell.setCellValue(gameSummary.scoresPerType().get(categoryType).doubleValue());
                    }
                }

                row.createCell(columnIndex++).setCellValue(gameSummary.pointsToKeep().stream().map(CriteriaType::getDescription).collect(joining(", ")));
                var keepCommentCell = row.createCell(columnIndex++);
                keepCommentCell.setCellValue(truncate(gameSummary.pointsToKeepComment(), EXCEL2007.getMaxTextLength()));
                keepCommentCell.setCellStyle(commentCellStyle);
                row.createCell(columnIndex++).setCellValue(gameSummary.pointsToImprove().stream().map(CriteriaType::getDescription).collect(joining(", ")));
                var improveCommentCell = row.createCell(columnIndex++);
                improveCommentCell.setCellValue(truncate(gameSummary.pointsToImproveComment(), EXCEL2007.getMaxTextLength()));
                improveCommentCell.setCellStyle(commentCellStyle);
            }

            for (int i = 0; i < columnIndex; i++) {
                if (i == keepCommentColumnIndex || i == improveCommentColumnIndex) {
                    sheet.setColumnWidth(i, COMMENT_COLUMN_WIDTH);
                } else {
                    sheet.autoSizeColumn(i);
                }
            }

            wb.write(out);
        }
    }

    private List<GameSummary> findForExport(LocalDate from, LocalDate to) {
        return jooqDsl.select(REPORT,
                              multiset(
                                      select(REPORT_COMMENT.TYPE,
                                             REPORT_COMMENT.SCORE)
                                              .from(REPORT_COMMENT)
                                              .where(REPORT_COMMENT.REPORT_ID.eq(REPORT.ID),
                                                     REPORT_COMMENT.SCORE.isNotNull())
                                              .orderBy(REPORT_COMMENT.ID.asc())
                                      ).convertFrom(it -> it.map(mapping(CommentScore::of))),
                              multiset(
                                      select(REPORT_CRITERIA.TYPE)
                                              .from(REPORT_CRITERIA)
                                              .join(REPORT_COMMENT).on(REPORT_COMMENT.ID.eq(REPORT_CRITERIA.REPORT_COMMENT_ID))
                                              .where(REPORT_COMMENT.REPORT_ID.eq(REPORT.ID),
                                                     REPORT_CRITERIA.STATE.eq(CriteriaState.TRUE.name()))
                                              .orderBy(REPORT_CRITERIA.ID.asc())
                                      ).convertFrom(it -> it.map(mapping(v -> CriteriaType.valueOf(v)))),
                              multiset(
                                      select(REPORT_COMMENT.TYPE,
                                             REPORT_COMMENT.COMMENT)
                                              .from(REPORT_COMMENT)
                                              .where(REPORT_COMMENT.REPORT_ID.eq(REPORT.ID),
                                                     REPORT_COMMENT.TYPE.in(POINTS_TO_KEEP.name(), POINTS_TO_IMPROVE.name()),
                                                     REPORT_COMMENT.COMMENT.isNotNull())
                                              .orderBy(REPORT_COMMENT.ID.asc())
                                      ).convertFrom(it -> it.map(mapping(CommentText::of)))
                             )
                      .from(REPORT)
                      .where(REPORT.FINISHED_AT.isNotNull(),
                             REPORT.GAME_DATE.ge(from),
                             REPORT.GAME_DATE.le(to))
                      .orderBy(REPORT.GAME_DATE.desc(), REPORT.GAME_NUMBER.desc(), REPORT.REPORTEE_NAME.desc())
                      .fetch(it -> {
                          var report = it.value1();
                          var scores = it.value2().stream().collect(toMap(CommentScore::commentType, CommentScore::score));
                          var pointsToKeep = it.value3().stream().filter(p -> p.getCategoryType() == POINTS_TO_KEEP).toList();
                          var pointsToImprove = it.value3().stream().filter(p -> p.getCategoryType() == POINTS_TO_IMPROVE).toList();
                          var comments = it.value4().stream().collect(toMap(CommentText::commentType, CommentText::comment));
                          return new GameSummary(report.getGameDate(), report.getGameNumber(), report.getGameCompetition(),
                                                 "%s - %s".formatted(report.getGameHomeTeam(), report.getGameGuestTeam()),
                                                 report.getCoachName(), report.getReporteeName(), Rank.of(report.getReporteeRank()).map(Rank::name)
                                                                                                      .orElse(""), report.getOverallScore(), report.getInternal(),
                                                 scores,
                                                 pointsToKeep, comments.getOrDefault(POINTS_TO_KEEP, ""),
                                                 pointsToImprove, comments.getOrDefault(POINTS_TO_IMPROVE, ""));
                      });
    }

    private record GameSummary(LocalDate date, String gameNumber, String competition, String teams, String coach, String referee, String refereeRank, BigDecimal overallScore, boolean internal,
                               Map<CategoryType, BigDecimal> scoresPerType,
                               List<CriteriaType> pointsToKeep, String pointsToKeepComment,
                               List<CriteriaType> pointsToImprove, String pointsToImproveComment) {

    }

    private record CommentScore(CategoryType commentType, BigDecimal score) {
        public static CommentScore of(String categoryType, BigDecimal score) {
            return new CommentScore(CategoryType.valueOf(categoryType), score);
        }
    }

    private record CommentText(CategoryType commentType, String comment) {
        public static CommentText of(String categoryType, String comment) {
            return new CommentText(CategoryType.valueOf(categoryType), comment);
        }
    }

}
