package com.finguard.invoicing.internal;

import com.finguard.shared.IndianState;
import com.finguard.shared.Money;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;

/** Chooses which taxes apply and calculates each one. It does not use the database. */
@Service
class TaxCalculationService {

    /** One tax on one line. */
    record Tax(TaxType type, BigDecimal percentage, BigDecimal taxableAmount, BigDecimal amount) {
    }

    SupplyType supplyType(String sellerStateCode, String placeOfSupply) {
        return sellerStateCode.equals(placeOfSupply) ? SupplyType.INTRA_STATE : SupplyType.INTER_STATE;
    }

    /** Each tax is rounded separately. Nil-rated and exempt rates have no components, so no tax. */
    List<Tax> taxes(Collection<TaxRateComponent> components, SupplyType supplyType, String sellerStateCode,
            BigDecimal taxableAmount) {
        return components.stream()
                .filter(component -> component.supplyType() == supplyType)
                .map(component -> new Tax(typeIn(sellerStateCode, component.taxType()), component.percentage(),
                        taxableAmount, Money.percentageOf(taxableAmount, component.percentage())))
                .sorted(Comparator.comparing(Tax::type))
                .toList();
    }

    private static TaxType typeIn(String sellerStateCode, TaxType type) {
        var usesUtgst = IndianState.fromCode(sellerStateCode).orElseThrow().usesUtgst();
        return type == TaxType.SGST && usesUtgst ? TaxType.UTGST : type;
    }
}
