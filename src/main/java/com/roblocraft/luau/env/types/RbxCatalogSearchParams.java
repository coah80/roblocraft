package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class RbxCatalogSearchParams {
    static final Meta.Type<RbxCatalogSearchParams> TYPE = new Meta.Type<>("CatalogSearchParams", 48, RbxCatalogSearchParams.class);
    static final long MAX_PRICE = 2147483647L;

    public String searchKeyword = "", creatorName = "";
    public long minPrice, maxPrice = MAX_PRICE, creatorId, limit = 30;
    public RbxEnumItem sortType = RbxEnumItem.get("CatalogSortType", "Relevance"), sortAggregation = RbxEnumItem.get("CatalogSortAggregation", "AllTime"),
        categoryFilter = RbxEnumItem.get("CatalogCategoryFilter", "None"), salesTypeFilter = RbxEnumItem.get("SalesTypeFilter", "All"),
        creatorType = RbxEnumItem.get("CreatorTypeFilter", "All");
    public List<RbxEnumItem> bundleTypes = List.of(), assetTypes = List.of();
    public boolean includeOffSale;

    public static RbxCatalogSearchParams from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    static String values(List<RbxEnumItem> items) {
        StringBuilder b = new StringBuilder();
        for (RbxEnumItem i : items) b.append(b.length() == 0 ? "" : ",").append(i.value);
        return b.toString();
    }

    @Override
    public String toString() {
        return "CatalogSearchParams{SearchKeyword=" + searchKeyword + (minPrice != 0 ? ", MinPrice=" + minPrice : "") + (maxPrice != MAX_PRICE ? ", MaxPrice=" + maxPrice : "")
            + ", CategoryFilter=" + categoryFilter.name + ", SortType=" + sortType.name + ", SortAggregation=" + sortAggregation.name + ", SalesTypeFilter=" + salesTypeFilter.name
            + ", CreatorName=" + creatorName + ", Limit=" + limit + (creatorId != 0 ? ", CreatorId=" + creatorId : "") + ", CreatorType=" + creatorType.name
            + ", BundleTypes=" + values(bundleTypes) + ", AssetTypes=" + values(assetTypes) + ", IncludeOffSale=" + includeOffSale + "}";
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof RbxCatalogSearchParams p && searchKeyword.equals(p.searchKeyword) && creatorName.equals(p.creatorName) && minPrice == p.minPrice
            && maxPrice == p.maxPrice && creatorId == p.creatorId && limit == p.limit && sortType == p.sortType && sortAggregation == p.sortAggregation
            && categoryFilter == p.categoryFilter && salesTypeFilter == p.salesTypeFilter && creatorType == p.creatorType && bundleTypes.equals(p.bundleTypes)
            && assetTypes.equals(p.assetTypes) && includeOffSale == p.includeOffSale;
    }

    @Override
    public int hashCode() {
        return Objects.hash(searchKeyword, creatorName, minPrice, maxPrice, creatorId, limit, bundleTypes, assetTypes, includeOffSale);
    }

    static RbxEnumItem enumValue(LuaState L, String enumName) {
        RbxEnumItem it = RbxEnumItem.to(L, 3);
        if (it == null) L.luaL_error("Invalid value for enum '%s'", enumName);
        if (!it.isA(enumName)) L.luaL_error("Invalid type '%s' for enum '%s'", it.enumName, enumName);
        return it;
    }

    static List<RbxEnumItem> enumArray(LuaState L, String enumName) {
        ArrayList<RbxEnumItem> out = new ArrayList<>();
        if (L.lua_type(3) == Lua.LUA_TTABLE) {
            int n = L.lua_objlen(3);
            for (int i = 1; i <= n; i++) {
                L.lua_rawgeti(3, i);
                RbxEnumItem it = RbxEnumItem.to(L, -1);
                L.lua_pop(1);
                if (it == null || !it.isA(enumName)) { out = null; break; }
                out.add(it);
            }
        } else out = null;
        if (out == null) L.luaL_error("Invalid value for property, should be an array of enum '%s'", enumName);
        return List.copyOf(out);
    }

    static void pushArray(LuaState L, List<RbxEnumItem> items) {
        L.lua_createtable(items.size(), 0);
        for (int i = 0; i < items.size(); i++) {
            L.pushvalueRaw(items.get(i).toLua());
            L.lua_rawseti(-2, i + 1);
        }
        L.lua_setreadonly(-1, true);
    }

    static {
        TYPE.props("SearchKeyword", "MinPrice", "MaxPrice", "SortType", "SortAggregation", "CategoryFilter", "SalesTypeFilter", "BundleTypes", "AssetTypes",
            "IncludeOffSale", "CreatorName", "CreatorType", "CreatorId", "Limit");
        TYPE.tostring(RbxCatalogSearchParams::toString);
        TYPE.getter((L, p, key) -> {
            switch (key) {
                case "SearchKeyword" -> L.lua_pushstring(p.searchKeyword);
                case "MinPrice" -> L.lua_pushnumber(p.minPrice);
                case "MaxPrice" -> L.lua_pushnumber(p.maxPrice);
                case "SortType" -> L.pushvalueRaw(p.sortType.toLua());
                case "SortAggregation" -> L.pushvalueRaw(p.sortAggregation.toLua());
                case "CategoryFilter" -> L.pushvalueRaw(p.categoryFilter.toLua());
                case "SalesTypeFilter" -> L.pushvalueRaw(p.salesTypeFilter.toLua());
                case "BundleTypes" -> pushArray(L, p.bundleTypes);
                case "AssetTypes" -> pushArray(L, p.assetTypes);
                case "IncludeOffSale" -> L.lua_pushboolean(p.includeOffSale);
                case "CreatorName" -> L.lua_pushstring(p.creatorName);
                case "CreatorType" -> L.pushvalueRaw(p.creatorType.toLua());
                case "CreatorId" -> L.lua_pushnumber(p.creatorId);
                case "Limit" -> L.lua_pushnumber(p.limit);
                default -> L.luaL_errorPlain("'%s' is not a valid member of CatalogSearchParams", key);
            }
            return true;
        });
        TYPE.setter((L, p, key) -> {
            switch (key) {
                case "SearchKeyword" -> p.searchKeyword = L.luaL_checkstring(3);
                case "MinPrice" -> p.minPrice = (long) L.luaL_checknumber(3);
                case "MaxPrice" -> p.maxPrice = (long) L.luaL_checknumber(3);
                case "SortType" -> p.sortType = enumValue(L, "CatalogSortType");
                case "SortAggregation" -> p.sortAggregation = enumValue(L, "CatalogSortAggregation");
                case "CategoryFilter" -> p.categoryFilter = enumValue(L, "CatalogCategoryFilter");
                case "SalesTypeFilter" -> p.salesTypeFilter = enumValue(L, "SalesTypeFilter");
                case "BundleTypes" -> p.bundleTypes = enumArray(L, "BundleType");
                case "AssetTypes" -> p.assetTypes = enumArray(L, "AvatarAssetType");
                case "IncludeOffSale" -> p.includeOffSale = L.lua_toboolean(3);
                case "CreatorName" -> p.creatorName = L.luaL_checkstring(3);
                case "CreatorType" -> p.creatorType = enumValue(L, "CreatorTypeFilter");
                case "CreatorId" -> p.creatorId = (long) L.luaL_checknumber(3);
                case "Limit" -> p.limit = (long) L.luaL_checknumber(3);
                default -> {
                    return false;
                }
            }
            return true;
        });
        TYPE.meta("__eq", Meta.eqFn(TYPE));
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 1);
        Meta.reg(L, "new", l -> {
            TYPE.push(l, new RbxCatalogSearchParams());
            return 1;
        });
        Meta.global(L, "CatalogSearchParams");
    }
}
