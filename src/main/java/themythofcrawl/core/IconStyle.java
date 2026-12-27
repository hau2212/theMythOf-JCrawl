package themythofcrawl.core;

/** V_16.23: how the icon of a branch is drawn, the same in every tree, table and list. */
public enum IconStyle {
    LINE("Nét", "Chỉ có nét, không nền"),
    TILE("Ô màu", "Hình trắng trên nền màu của cụm"),
    WORD("Chữ", "Ghi thẳng loại nhánh");

    public final String label;
    public final String says;

    IconStyle(String label, String says) {
        this.label = label;
        this.says = says;
    }

    public static IconStyle of(String name) {
        for (IconStyle s : values()) {
            if (s.name().equalsIgnoreCase(name)) {
                return s;
            }
        }
        return LINE;
    }
}
