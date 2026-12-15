package com.tamsen.rfidreport.service;

import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.itextpdf.text.BaseColor;
import com.itextpdf.text.Element;
import com.itextpdf.text.Font;
import com.itextpdf.text.Phrase;
import com.itextpdf.text.pdf.PdfPCell;
import com.tamsen.rfidreport.dto.OfflineDevice;
import com.tamsen.rfidreport.dto.NonPunchingRow;
import com.tamsen.rfidreport.dto.StaffFoodRow;
import org.springframework.stereotype.Service;
import com.tamsen.rfidreport.model.EmployeeFloorSummary;

@Service
public class CsvReportGenerator {

	// Place this inside the same top-level class (as a static nested class) or in its own file.
	public static class LocationCounts {
		public long breakfast = 0;
		public long lunch = 0;
		public long dinner = 0;
		public long total = 0;
	}



	public byte[] generateTowerSummaryCsv(List<EmployeeFloorSummary> summaries,
	                                          LocalDate reportDate,
	                                          String location) {
	        StringBuilder sb = new StringBuilder();
	        sb.append("Employee ID,Name,Designation,A,B,C,D,E,Expected,Actual,Missing,Total\n");

	        for (EmployeeFloorSummary s : summaries) {
	            sb.append(s.getEmployeeId()).append(",")
	              .append(s.getEmployeeName()).append(",")
	              .append(s.getDesignation()).append(",")
	              .append(s.getTowerA()).append(",")
	              .append(s.getTowerB()).append(",")
	              .append(s.getTowerC()).append(",")
	              .append(s.getTowerD()).append(",")
	              .append(s.getTowerE()).append(",")
	              .append(s.getExpectedPunch()).append(",")
	              .append(s.getTotal()).append(",")
	              .append(s.getMissingPunch()).append(",")
	              .append(s.getRawCount()).append("\n");
	        }

	        return sb.toString().getBytes(StandardCharsets.UTF_8);
	    }

		// Non punching CSV report

	public byte[] generateNonPunchingCsv(List<NonPunchingRow> rows, LocalDate reportDate, String location) {
		if (rows == null) rows = List.of();

		StringBuilder sb = new StringBuilder();
		// Optional metadata
		if (reportDate != null || (location != null && !location.isBlank())) {
			String dateStr = reportDate == null ? "" : reportDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
			sb.append("Report,Non-Punching Report");
			if (!dateStr.isEmpty()) sb.append(",Date,").append(escapeCsv(dateStr));
			if (location != null && !location.isBlank()) sb.append(",Location,").append(escapeCsv(location));
			sb.append("\n");
		}

		sb.append("S.No,Employee ID,Name,Designation\n");
		int idx = 1;
		for (NonPunchingRow r : rows) {
			sb.append(idx++).append(',')
					.append(escapeCsv(r.getEmployeeId())).append(',')
					.append(escapeCsv(r.getEmployeeName())).append(',')
					.append(escapeCsv(r.getDesignation())).append('\n');
		}
		return sb.toString().getBytes(StandardCharsets.UTF_8);
	}


	// Timing CsvReportGenerator
	public byte[] generateTimingCsv(List<Map<String, Object>> timingRows, LocalDate reportDate, String location) {
		if (timingRows == null) timingRows = List.of();

		StringBuilder sb = new StringBuilder();

		// Optional metadata row
		String dateStr = reportDate == null ? "" : reportDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
		sb.append("Report,Timing Report");
		if (!dateStr.isEmpty()) sb.append(",Date,").append(escapeCsv(dateStr));
		if (location != null && !location.isBlank()) sb.append(",Location,").append(escapeCsv(location));
		sb.append("\n");

		// Header
		sb.append("Interval,Time,Employee ID,Employee Name,Tower,Count\n");

		// Rows
		for (Map<String, Object> row : timingRows) {
			String interval = safeToString(row.get("interval"));
			String time = safeToString(row.get("time"));
			String employeeId = safeToString(row.get("employeeId"));
			String employeeName = safeToString(row.get("employeeName"));
			String tower = safeToString(row.get("tower"));
			String count = safeToString(row.get("count"));

			sb.append(escapeCsv(interval)).append(',')
					.append(escapeCsv(time)).append(',')
					.append(escapeCsv(employeeId)).append(',')
					.append(escapeCsv(employeeName)).append(',')
					.append(escapeCsv(tower)).append(',')
					.append(escapeCsv(count)).append('\n');
		}

		return sb.toString().getBytes(StandardCharsets.UTF_8);
	}

	public byte[] generateOfflineCsv(List<OfflineDevice> devices, LocalDate reportDate, String location) {
		if (devices == null) devices = List.of();

		StringBuilder sb = new StringBuilder();

		// Optional metadata row
		String dateStr = reportDate == null ? "" : reportDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
		sb.append("Report,Offline Report");
		if (!dateStr.isEmpty()) sb.append(",Date,").append(escapeCsv(dateStr));
		if (location != null && !location.isBlank()) sb.append(",Location,").append(escapeCsv(location));
		sb.append("\n");

		// Header
		sb.append("S.No,Room/Device,Floor,Location\n");

		int idx = 1;
		for (OfflineDevice d : devices) {
			sb.append(idx++).append(',')
					.append(escapeCsv(d.getRoomNumber())).append(',')
					.append(escapeCsv(d.getFloorNumber())).append(',')
					.append(escapeCsv(d.getLocation())).append('\n');
		}

		// Footer / totals line
		sb.append("\n");
		sb.append("Total Devices,").append(devices.size()).append('\n');

		return sb.toString().getBytes(StandardCharsets.UTF_8);
	}

// staff food csv formate download api  call direclty

	public byte[] generateStaffFoodReportCsv(List<StaffFoodRow> rows, LocalDate date, String location) throws IOException {
		if (rows == null) rows = List.of();

		final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

		try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
			 BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(baos, StandardCharsets.UTF_8))) {

			// Optional BOM for Excel compatibility
			writer.write('\uFEFF');

			// Header lines
			writer.write("Staff Food Report");
			writer.newLine();
			String headerText = "Location: " + (location == null ? "ALL" : location.toUpperCase())
					+ "    Date: " + (date == null ? "" : date.format(DATE_FMT));
			writer.write(headerText);
			writer.newLine();
			writer.newLine();

			// Column headers
			String[] headers = new String[]{
					"S.No","Emp Code","Name","Location","Designation","Place Type","Breakfast","Lunch","Dinner"
			};
			writer.write(String.join(",", escapeCsv(headers)));
			writer.newLine();

			// Data rows
			int sno = 1;
			for (StaffFoodRow r : rows) {
				String[] cols = new String[]{
						Optional.ofNullable(r.getsNo()).map(Object::toString).orElse(String.valueOf(sno++)),
						r.getEmployeeNo() == null ? "" : r.getEmployeeNo(),
						r.getName() == null ? "" : r.getName(),
						r.getLocation() == null ? "" : r.getLocation(),
						r.getDesignation() == null ? "" : r.getDesignation(),
						r.getPlaceType() == null ? "" : r.getPlaceType(),
						r.getBreakfast() == null ? "N" : r.getBreakfast(),
						r.getLunch() == null ? "N" : r.getLunch(),
						r.getDinner() == null ? "N" : r.getDinner()
				};
				writer.write(String.join(",", escapeCsv(cols)));
				writer.newLine();
			}

			// --- compute per-location and overall counts ---
			Map<String, LocationCounts> locationCounts = new LinkedHashMap<>();
			long overallBreakfast = 0L, overallLunch = 0L, overallDinner = 0L, overallTotal = 0L;

			for (StaffFoodRow r : rows) {
				String loc = r.getLocation() == null ? "Unknown" : r.getLocation().trim();
				LocationCounts lc = locationCounts.computeIfAbsent(loc, k -> new LocationCounts());
				if ("Y".equalsIgnoreCase(r.getBreakfast())) { lc.breakfast++; overallBreakfast++; }
				if ("Y".equalsIgnoreCase(r.getLunch()))     { lc.lunch++;     overallLunch++; }
				if ("Y".equalsIgnoreCase(r.getDinner()))    { lc.dinner++;    overallDinner++; }
				lc.total++; overallTotal++;
			}

			writer.newLine();
			writer.write("Location Summary");
			writer.newLine();
			writer.write(String.join(",", escapeCsv(new String[]{"Location","Breakfast","Lunch","Dinner","Total"})));
			writer.newLine();

			for (Map.Entry<String, LocationCounts> e : locationCounts.entrySet()) {
				String[] cols = new String[]{
						e.getKey(),
						String.valueOf(e.getValue().breakfast),
						String.valueOf(e.getValue().lunch),
						String.valueOf(e.getValue().dinner),
						String.valueOf(e.getValue().total)
				};
				writer.write(String.join(",", escapeCsv(cols)));
				writer.newLine();
			}

			// Totals row
			writer.write(String.join(",", escapeCsv(new String[]{
					"Total Count",
					String.valueOf(overallBreakfast),
					String.valueOf(overallLunch),
					String.valueOf(overallDinner),
					String.valueOf(overallTotal)
			})));
			writer.newLine();
			writer.newLine();

			// Location conclusions
			writer.write("Location Conclusions");
			writer.newLine();
			for (Map.Entry<String, LocationCounts> e : locationCounts.entrySet()) {
				LocationCounts lc = e.getValue();
				String line = String.format("%s: Breakfast %d, Lunch %d, Dinner %d — Total %d",
						e.getKey(), lc.breakfast, lc.lunch, lc.dinner, lc.total);
				writer.write(line);
				writer.newLine();
			}

			writer.newLine();
			writer.write("Legend");
			writer.newLine();
			writer.write("Breakfast: 06:00–10:00");
			writer.newLine();
			writer.write("Lunch: 12:00–15:00");
			writer.newLine();
			writer.write("Dinner: 19:00–22:00");
			writer.newLine();
			writer.write("Note: Report shows Y/N if employee had at least one swipe in the meal window at a Dining place.");
			writer.newLine();

			writer.flush();
			return baos.toByteArray();
		}
	}



	// Inline CSV escaping helper used by the CSV method
	private String[] escapeCsv(String[] cols) {
		String[] out = new String[cols.length];
		for (int i = 0; i < cols.length; i++) {
			String s = cols[i] == null ? "" : cols[i];
			if (s.contains("\"")) s = s.replace("\"", "\"\"");
			if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
				s = "\"" + s + "\"";
			}
			out[i] = s;
		}
		return out;
	}




	// Helper methods (add to the same class if not present)
	private String escapeCsv(String s) {
		if (s == null) return "";
		String value = s;
		// If contains special chars, wrap in quotes and escape internal quotes
		if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
			value = "\"" + value.replace("\"", "\"\"") + "\"";
		}
		return value;
	}

	private String safeToString(Object o) {
		return o == null ? "" : String.valueOf(o);
	}






	// Helper cell makers (class-level methods)
	private PdfPCell makeHeaderCell(String text, Font font, int align) {
		PdfPCell cell = new PdfPCell(new Phrase(text == null ? "" : text, font));
		cell.setHorizontalAlignment(align);
		cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
		cell.setBackgroundColor(new BaseColor(230, 230, 230));
		cell.setPadding(6f);
		return cell;
	}

}


