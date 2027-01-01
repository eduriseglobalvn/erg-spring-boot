package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsViews.Accessory;
import com.erg.ergspringboot.ams.AmsViews.Asset;
import com.erg.ergspringboot.ams.persistence.AmsAccessory;
import com.erg.ergspringboot.ams.persistence.AmsAccessoryRepository;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.ams.persistence.AmsCategory;
import com.erg.ergspringboot.ams.persistence.AmsCategoryRepository;
import com.erg.ergspringboot.ams.persistence.AmsContract;
import com.erg.ergspringboot.ams.persistence.AmsContractRepository;
import com.erg.ergspringboot.ams.persistence.AmsLot;
import com.erg.ergspringboot.ams.persistence.AmsLotRepository;
import com.erg.ergspringboot.ams.persistence.AmsRoom;
import com.erg.ergspringboot.ams.persistence.AmsRoomRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Entity to view, resolving names in bulk (one query per kind, not per asset). Money only for who may read costs. */
@Component
class AssetMapper {

    static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int DEFAULT_LIFE_MONTHS = 36;

    private final AmsCategoryRepository categories;
    private final AmsRoomRepository rooms;
    private final AmsLotRepository lots;
    private final AmsContractRepository contracts;
    private final AmsAccessoryRepository accessories;
    private final EducationUnitRepository schools;
    private final Clock clock;

    AssetMapper(AmsCategoryRepository categories, AmsRoomRepository rooms, AmsLotRepository lots,
            AmsContractRepository contracts, AmsAccessoryRepository accessories, EducationUnitRepository schools,
            Clock clock) {
        this.accessories = accessories;
        this.categories = categories;
        this.rooms = rooms;
        this.lots = lots;
        this.contracts = contracts;
        this.schools = schools;
        this.clock = clock;
    }

    Asset view(AmsAsset asset, Actor actor) {
        return views(List.of(asset), actor).get(0);
    }

    List<Asset> views(List<AmsAsset> assets, Actor actor) {
        String tenant = actor.tenantId();
        Map<String, AmsCategory> cats = categories.findByTenantIdOrderByCodeAsc(tenant).stream()
                .collect(Collectors.toMap(AmsCategory::getId, Function.identity()));
        Map<String, String> schoolNames = schoolNames(tenant, ids(assets, AmsAsset::getSchoolId));
        Map<String, String> roomNames = rooms.findByTenantIdAndIdIn(tenant, ids(assets, AmsAsset::getRoomId)).stream()
                .collect(Collectors.toMap(AmsRoom::getId, AmsRoom::getName));
        Map<String, String> lotCodes = lots.findByTenantIdAndIdIn(tenant, ids(assets, AmsAsset::getLotId)).stream()
                .collect(Collectors.toMap(AmsLot::getId, AmsLot::getCode));
        Map<String, String> contractCodes = contracts.findByTenantIdAndIdIn(tenant, ids(assets, AmsAsset::getContractId))
                .stream().collect(Collectors.toMap(AmsContract::getId, AmsContract::getCode));
        Map<String, List<Accessory>> accessoryByAsset = assets.isEmpty() ? Map.of()
                : accessories.findByAssetIdInOrderByKindAsc(ids(assets, AmsAsset::getId)).stream()
                        .collect(Collectors.groupingBy(AmsAccessory::getAssetId,
                                Collectors.mapping(x -> new Accessory(x.getKind(), x.getSerial()), Collectors.toList())));
        YearMonth now = YearMonth.now(clock.withZone(VIETNAM));
        return assets.stream().map(a -> {
            AmsCategory category = cats.get(a.getCategoryId());
            return new Asset(a.getId(), a.getCode(), a.getQrToken(), a.getCategoryId(),
                    category == null ? null : category.getName(), a.getModel(), a.getSerial(), a.getBoardUuid(),
                    a.getStatus(), a.getOwnership(), a.getSchoolId(), schoolNames.get(a.getSchoolId()),
                    a.getRoomId(), roomNames.get(a.getRoomId()), a.getSeatNo(), a.getContractId(),
                    contractCodes.get(a.getContractId()), a.getLotId(), lotCodes.get(a.getLotId()),
                    a.getOwnerUserName(), a.getPurchaseDate(), a.getAcceptanceDate(),
                    actor.costRead() ? a.getCost() : null, actor.costRead() ? bookValue(a, category, now) : null,
                    a.getWarrantyUntil(), a.getLabelState(), a.getNote(), accessoryByAsset.getOrDefault(a.getId(), List.of()));
        }).toList();
    }

    /** Book value as of the current month; closed periods are frozen by the finance part, not here. */
    static Long bookValue(AmsAsset asset, AmsCategory category, YearMonth now) {
        if (asset.getCost() == null) return null;
        int life = asset.getDepreciationMonths() != null ? asset.getDepreciationMonths()
                : category != null ? category.getUsefulLifeMonths() : DEFAULT_LIFE_MONTHS;
        return Depreciation.bookValue(asset.getCost(), life,
                Depreciation.startMonth(asset.getAcceptanceDate(), asset.getPurchaseDate()), now);
    }

    Map<String, String> schoolNames(String tenant, Collection<String> ids) {
        Map<String, String> names = new HashMap<>();
        if (ids.isEmpty()) return names;
        for (EducationUnit unit : schools.findAllById(ids)) {
            if (tenant.equals(unit.getTenantId())) names.put(unit.getId(), unit.getName());
        }
        return names;
    }

    private static List<String> ids(List<AmsAsset> assets, Function<AmsAsset, String> getter) {
        return assets.stream().map(getter).filter(Objects::nonNull).distinct().toList();
    }
}
