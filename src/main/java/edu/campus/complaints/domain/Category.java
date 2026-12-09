package edu.campus.complaints.domain;

/** Complaint categories, each with the department code it is usually routed to. */
public enum Category {
    CLASSROOM("Classroom Issues", "MAINT"),
    LABORATORY("Laboratory Issues", "ACAD"),
    HOSTEL("Hostel Issues", "HOSTEL"),
    LIBRARY("Library Issues", "LIB"),
    INTERNET_WIFI("Internet and Wi-Fi", "IT"),
    ELECTRICAL("Electrical Problems", "ELEC"),
    WATER_SUPPLY("Water Supply", "WASH"),
    SANITATION("Sanitation", "WASH"),
    TRANSPORTATION("Transportation", "TRANS"),
    INFRASTRUCTURE("Infrastructure", "MAINT"),
    OTHER("Other", null);

    private final String label;
    private final String defaultDepartmentCode;

    Category(String label, String defaultDepartmentCode) {
        this.label = label;
        this.defaultDepartmentCode = defaultDepartmentCode;
    }

    public String label() { return label; }
    public String defaultDepartmentCode() { return defaultDepartmentCode; }
}
