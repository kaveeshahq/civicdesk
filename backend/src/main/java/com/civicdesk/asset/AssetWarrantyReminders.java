package com.civicdesk.asset;

import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import com.civicdesk.accesscontrol.InstitutionRole;
import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.notification.Notice;
import com.civicdesk.notification.NotificationKind;
import com.civicdesk.notification.NotificationSubject;
import com.civicdesk.notification.ReminderRound;
import com.civicdesk.notification.ReminderSource;
import com.civicdesk.shared.security.Authorities;

import org.springframework.stereotype.Component;

/**
 * Reminds those who keep the register that the warranty of an asset is about to end, while a
 * fault can still be claimed for. Assets that were disposed of or entered by mistake are left
 * out.
 */
@Component
class AssetWarrantyReminders implements ReminderSource {

	private final AssetRepository assets;

	private final MemberDirectory members;

	AssetWarrantyReminders(AssetRepository assets, MemberDirectory members) {
		this.assets = assets;
		this.members = members;
	}

	@Override
	public void remind(ReminderRound round) {
		LocalDate today = round.today();
		List<Asset> ending = this.assets.findByStatusNotInAndWarrantyUntilBetweenOrderByWarrantyUntilAscIdAsc(
				EnumSet.of(AssetStatus.DISPOSED, AssetStatus.WITHDRAWN), today,
				today.plusDays(round.settings().warrantyNoticeDays()));
		if (ending.isEmpty()) {
			return;
		}
		// Asset Managers, as long as that role lets them see the whole register.
		List<UUID> keepers = this.members.findActiveWithRole(InstitutionRole.ASSET_MANAGER)
			.stream()
			.filter((member) -> member.may(Authorities.INSTITUTION_ASSET_VIEW))
			.map(MemberRef::membershipId)
			.toList();
		for (Asset asset : ending) {
			round.remind(new Notice(NotificationKind.WARRANTY_ENDING, NotificationSubject.ASSET, asset.getId(),
					asset.getAssetNumber(), "The warranty of " + asset.getDescription() + " ends on "
							+ asset.getWarrantyUntil() + "."),
					keepers);
		}
	}

}
