package com.faforever.moderatorclient.ui.main_window;

import com.faforever.moderatorclient.ui.domain.PlayerFX;
import com.faforever.moderatorclient.ui.domain.UniqueIdAssignmentFx;
import com.faforever.moderatorclient.ui.domain.UniqueIdFx;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * An account attribute Smurf Village compares between accounts, in lookup order: the API property it filters on,
 * its name in the status line, the setting that turns it on, and how to read its values from an account.
 */
enum SmurfLookupAttribute {
    UUID("uniqueIdAssignments.uniqueId.uuid", "uuid", SmurfLookupSettings::includeUUID, UniqueIdFx::getUuid),
    HASH("uniqueIdAssignments.uniqueId.hash", "hash", SmurfLookupSettings::includeHash, UniqueIdFx::getHash),
    IP("recentIpAddress", "ip", SmurfLookupSettings::includeIP, null),
    MEMORY_SERIAL_NUMBER("uniqueIdAssignments.uniqueId.memorySerialNumber", "memorySerialNumber",
            SmurfLookupSettings::includeMemorySerial, UniqueIdFx::getMemorySerialNumber),
    VOLUME_SERIAL_NUMBER("uniqueIdAssignments.uniqueId.volumeSerialNumber", "volumeSerialNumber",
            SmurfLookupSettings::includeVolumeSerial, UniqueIdFx::getVolumeSerialNumber),
    SERIAL_NUMBER("uniqueIdAssignments.uniqueId.serialNumber", "serialNumber",
            SmurfLookupSettings::includeSerial, UniqueIdFx::getSerialNumber),
    PROCESSOR_ID("uniqueIdAssignments.uniqueId.processorId", "processorId",
            SmurfLookupSettings::includeProcessorId, UniqueIdFx::getProcessorId),
    CPU_NAME("uniqueIdAssignments.uniqueId.name", "cpu", SmurfLookupSettings::includeCpuName, UniqueIdFx::getName),
    MANUFACTURER("uniqueIdAssignments.uniqueId.manufacturer", "manufacturer",
            SmurfLookupSettings::includeManufacturer, UniqueIdFx::getManufacturer);

    private final String property;
    private final String type;
    private final Predicate<SmurfLookupSettings> enabled;
    /** Reads the value from one hardware id; {@code null} for the IP, which is on the account itself. */
    private final Function<UniqueIdFx, String> uniqueIdValue;

    SmurfLookupAttribute(String property, String type, Predicate<SmurfLookupSettings> enabled,
                         Function<UniqueIdFx, String> uniqueIdValue) {
        this.property = property;
        this.type = type;
        this.enabled = enabled;
        this.uniqueIdValue = uniqueIdValue;
    }

    /** The API filter property, also the key in excluded_items.json and the auto-continue list. */
    String property() {
        return property;
    }

    /** Short name for the status line. */
    String type() {
        return type;
    }

    /** The last segment of the property, as shown in the lookup log. */
    String displayName() {
        return property.substring(property.lastIndexOf('.') + 1);
    }

    boolean isEnabled(SmurfLookupSettings settings) {
        return enabled.test(settings);
    }

    /** The non-blank values of this attribute on {@code player}. */
    Set<String> values(PlayerFX player) {
        Set<String> values = new LinkedHashSet<>();
        if (player == null) {
            return values;
        }
        if (uniqueIdValue == null) {
            addIfNotBlank(values, player.getRecentIpAddress());
            return values;
        }
        for (UniqueIdAssignmentFx assignment : player.getUniqueIdAssignments()) {
            UniqueIdFx uniqueId = assignment.getUniqueId();
            if (uniqueId != null) {
                addIfNotBlank(values, uniqueIdValue.apply(uniqueId));
            }
        }
        return values;
    }

    private static void addIfNotBlank(Set<String> values, String value) {
        if (value != null && !value.isBlank()) {
            values.add(value);
        }
    }
}
