package com.finguard.shared;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** States and union territories with their GST codes. Codes 25 and 28 are retired and left out. */
public enum IndianState {

    JAMMU_AND_KASHMIR("01", "Jammu and Kashmir"),
    HIMACHAL_PRADESH("02", "Himachal Pradesh"),
    PUNJAB("03", "Punjab"),
    CHANDIGARH("04", "Chandigarh"),
    UTTARAKHAND("05", "Uttarakhand"),
    HARYANA("06", "Haryana"),
    DELHI("07", "Delhi"),
    RAJASTHAN("08", "Rajasthan"),
    UTTAR_PRADESH("09", "Uttar Pradesh"),
    BIHAR("10", "Bihar"),
    SIKKIM("11", "Sikkim"),
    ARUNACHAL_PRADESH("12", "Arunachal Pradesh"),
    NAGALAND("13", "Nagaland"),
    MANIPUR("14", "Manipur"),
    MIZORAM("15", "Mizoram"),
    TRIPURA("16", "Tripura"),
    MEGHALAYA("17", "Meghalaya"),
    ASSAM("18", "Assam"),
    WEST_BENGAL("19", "West Bengal"),
    JHARKHAND("20", "Jharkhand"),
    ODISHA("21", "Odisha"),
    CHHATTISGARH("22", "Chhattisgarh"),
    MADHYA_PRADESH("23", "Madhya Pradesh"),
    GUJARAT("24", "Gujarat"),
    DADRA_AND_NAGAR_HAVELI_AND_DAMAN_AND_DIU("26", "Dadra and Nagar Haveli and Daman and Diu"),
    MAHARASHTRA("27", "Maharashtra"),
    KARNATAKA("29", "Karnataka"),
    GOA("30", "Goa"),
    LAKSHADWEEP("31", "Lakshadweep"),
    KERALA("32", "Kerala"),
    TAMIL_NADU("33", "Tamil Nadu"),
    PUDUCHERRY("34", "Puducherry"),
    ANDAMAN_AND_NICOBAR_ISLANDS("35", "Andaman and Nicobar Islands"),
    TELANGANA("36", "Telangana"),
    ANDHRA_PRADESH("37", "Andhra Pradesh"),
    LADAKH("38", "Ladakh");

    private final String code;
    private final String displayName;

    IndianState(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }

    public String code() {
        return code;
    }

    public String displayName() {
        return displayName;
    }

    /**
     * Whether sales within this territory carry UTGST instead of SGST. This follows the definition of
     * "Union territory" in section 2(8) of the UTGST Act, 2017. Delhi, Puducherry and Jammu and Kashmir
     * have their own legislatures and use SGST.
     */
    public boolean usesUtgst() {
        return switch (this) {
            case ANDAMAN_AND_NICOBAR_ISLANDS, LAKSHADWEEP, DADRA_AND_NAGAR_HAVELI_AND_DAMAN_AND_DIU, LADAKH,
                    CHANDIGARH -> true;
            default -> false;
        };
    }

    public static Optional<IndianState> fromCode(String code) {
        return all().stream().filter(state -> state.code.equals(code)).findFirst();
    }

    public static List<IndianState> all() {
        return Arrays.asList(values());
    }
}
