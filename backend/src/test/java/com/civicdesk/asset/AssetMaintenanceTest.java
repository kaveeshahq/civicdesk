package com.civicdesk.asset;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.civicdesk.shared.error.DomainException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What a record of work on an asset must say, and what becomes of one entered by mistake. */
class AssetMaintenanceTest {

	private static final LocalDate DONE = LocalDate.of(2026, 12, 1);

	private static final UUID ASSET = UUID.randomUUID();

	private static final UUID CASE = UUID.randomUUID();

	private static final UUID OFFICER = UUID.randomUUID();

	private static AssetMaintenance repair() {
		return AssetMaintenance.record(ASSET, DONE, MaintenanceKind.REPAIR, "  Replaced the power supply. ",
				" ABC Computers, Colombo 03 ", new BigDecimal("12500"), CASE, OFFICER);
	}

	@Test
	void aRecordSaysWhatWasDoneWhenByWhomAndAtWhatCost() {
		AssetMaintenance record = repair();

		assertThat(record.getAssetId()).isEqualTo(ASSET);
		assertThat(record.getPerformedOn()).isEqualTo(DONE);
		assertThat(record.getKind()).isEqualTo(MaintenanceKind.REPAIR);
		assertThat(record.getDescription()).isEqualTo("Replaced the power supply.");
		assertThat(record.getPerformedBy()).isEqualTo("ABC Computers, Colombo 03");
		assertThat(record.getCost()).isEqualTo(new BigDecimal("12500.00"));
		assertThat(record.getCaseId()).isEqualTo(CASE);
		assertThat(record.getRecordedBy()).isEqualTo(OFFICER);
		assertThat(record.isWithdrawn()).isFalse();
		assertThat(record.described()).isEqualTo("Repair on 2026-12-01 by ABC Computers, Colombo 03");
	}

	@Test
	void theCostAndTheCaseMayBeLeftOut() {
		AssetMaintenance record = AssetMaintenance.record(ASSET, DONE, MaintenanceKind.INSPECTION,
				"Checked and cleaned.", "IT Unit", null, null, OFFICER);

		assertThat(record.getCost()).isNull();
		assertThat(record.getCaseId()).isNull();
		assertThat(record.described()).isEqualTo("Inspection on 2026-12-01 by IT Unit");
	}

	@Test
	void aRecordIsNotWrittenWithoutItsEssentials() {
		assertThatThrownBy(() -> AssetMaintenance.record(null, DONE, MaintenanceKind.REPAIR, "Fixed", "IT Unit", null,
				null, OFFICER))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AssetMaintenance.record(ASSET, null, MaintenanceKind.REPAIR, "Fixed", "IT Unit", null,
				null, OFFICER))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(
				() -> AssetMaintenance.record(ASSET, DONE, null, "Fixed", "IT Unit", null, null, OFFICER))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AssetMaintenance.record(ASSET, DONE, MaintenanceKind.REPAIR, "   ", "IT Unit", null,
				null, OFFICER))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AssetMaintenance.record(ASSET, DONE, MaintenanceKind.REPAIR, "Fixed", " ", null, null,
				OFFICER))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AssetMaintenance.record(ASSET, DONE, MaintenanceKind.REPAIR, "Fixed", "IT Unit", null,
				null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AssetMaintenance.record(ASSET, DONE, MaintenanceKind.REPAIR, "Fixed", "IT Unit",
				new BigDecimal("-0.01"), null, OFFICER))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void aRecordEnteredByMistakeIsWithdrawnOnceWithAReason() {
		AssetMaintenance record = repair();
		UUID storeKeeper = UUID.randomUUID();

		assertThatThrownBy(() -> record.withdraw("  ", storeKeeper)).isInstanceOf(IllegalArgumentException.class);
		assertThat(record.isWithdrawn()).isFalse();

		record.withdraw("  Written on the wrong computer. ", storeKeeper);

		assertThat(record.isWithdrawn()).isTrue();
		assertThat(record.getWithdrawnReason()).isEqualTo("Written on the wrong computer.");
		assertThat(record.getWithdrawnBy()).isEqualTo(storeKeeper);
		// It keeps what it said.
		assertThat(record.getDescription()).isEqualTo("Replaced the power supply.");
		assertThatThrownBy(() -> record.withdraw("Again", storeKeeper)).isInstanceOfSatisfying(DomainException.class,
				(ex) -> assertThat(ex.code()).isEqualTo("asset.maintenance-withdrawn"));
		assertThat(record.getWithdrawnReason()).isEqualTo("Written on the wrong computer.");
	}

	@Test
	void everyKindOfWorkHasAName() {
		for (MaintenanceKind kind : MaintenanceKind.values()) {
			assertThat(kind.label()).isNotBlank();
		}
	}

}
