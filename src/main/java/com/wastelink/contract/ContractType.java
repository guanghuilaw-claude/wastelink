package com.wastelink.contract;

import java.util.Set;

import com.wastelink.tenant.TenantType;

/**
 * 合同类型。
 * <ul>
 *   <li>收购合同：供应端（卖）→ 供应链服务企业（买），价格由双方约定，平台不设默认值；</li>
 *   <li>供货合同：供应链服务企业或供应端自己（卖）→ 垃圾焚烧厂（买），签约时带入平台默认价格模板。</li>
 * </ul>
 */
public enum ContractType {
    PURCHASE("收购合同", Set.of(TenantType.SUPPLIER), Set.of(TenantType.SERVICE_PROVIDER)),
    SUPPLY("供货合同", Set.of(TenantType.SERVICE_PROVIDER, TenantType.SUPPLIER), Set.of(TenantType.INCINERATOR));

    private final String label;
    private final Set<TenantType> sellerTypes;
    private final Set<TenantType> buyerTypes;

    ContractType(String label, Set<TenantType> sellerTypes, Set<TenantType> buyerTypes) {
        this.label = label;
        this.sellerTypes = sellerTypes;
        this.buyerTypes = buyerTypes;
    }

    public String label() {
        return label;
    }

    public boolean canSell(TenantType t) {
        return sellerTypes.contains(t);
    }

    public boolean canBuy(TenantType t) {
        return buyerTypes.contains(t);
    }
}
