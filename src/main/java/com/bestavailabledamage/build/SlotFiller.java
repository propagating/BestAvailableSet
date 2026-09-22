/*
 * Copyright (c) 2026, propagating <propagating@protonmail.com>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.bestavailabledamage.build;

import com.bestavailabledamage.data.AttackType;
import com.bestavailabledamage.data.EquipmentEntry;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Fills every non-weapon slot with the best owned item for the attack type. The owned list
 * is indexed by slot once, and the best plain item per slot and type is remembered, since
 * every loadout of a type shares the same head, cape, neck, body, legs, hands, feet and
 * ring: only ammo and the shield depend on the weapon. Runs on the client thread, so this
 * keeps a build from stalling a frame on a large bank.
 */
public class SlotFiller
{
	static final String BLOWPIPE = "Toxic blowpipe";

	private static final Map<AttackType, Comparator<EquipmentEntry>> PREFERENCE = new EnumMap<>(AttackType.class);

	static
	{
		for (AttackType type : AttackType.values())
		{
			PREFERENCE.put(type, Comparator
				.comparingInt((EquipmentEntry e) -> type.strengthOf(e))
				.thenComparingInt(type::accuracyOf)
				.thenComparingInt(EquipmentEntry::getPrayer)
				.thenComparing(EquipmentEntry::getName, Comparator.reverseOrder())
				.thenComparingInt(e -> e.getId() == e.getBaseId() ? 1 : 0)
				.thenComparing(Comparator.comparingInt(EquipmentEntry::getId).reversed()));
		}
	}

	private final Map<String, List<EquipmentEntry>> bySlot = new HashMap<>();
	// best plain item per type and slot, filled on first use; a slot with nothing owned maps to null
	private final Map<AttackType, Map<String, EquipmentEntry>> bestPlain = new EnumMap<>(AttackType.class);

	public SlotFiller(List<EquipmentEntry> owned)
	{
		for (EquipmentEntry e : owned)
		{
			bySlot.computeIfAbsent(e.getSlot(), s -> new ArrayList<>()).add(e);
		}
	}

	/**
	 * @param element the target's weakness element (lowercase, e.g. "fire") when this is an
	 *                elemental magic loadout, else null
	 */
	public Map<String, EquipmentEntry> fill(EquipmentEntry weapon, AttackType type, String element)
	{
		Map<String, EquipmentEntry> gear = new LinkedHashMap<>();
		for (String slot : LoadoutBuilder.SLOTS)
		{
			gear.put(slot, null);
		}
		gear.put("weapon", weapon);
		for (String slot : LoadoutBuilder.SLOTS)
		{
			if (slot.equals("weapon"))
			{
				continue;
			}
			if (slot.equals("shield") && weapon.isTwoHanded())
			{
				continue;
			}
			if (slot.equals("ammo"))
			{
				gear.put("ammo", ammoFor(weapon, type));
				continue;
			}
			if (slot.equals("shield") && element != null)
			{
				String tomeName = "tome of " + element;
				EquipmentEntry tome = best(type, "shield", e -> lowerName(e).equals(tomeName));
				if (tome != null)
				{
					gear.put("shield", tome);
					continue;
				}
			}
			gear.put(slot, bestPlain(type, slot));
		}
		return gear;
	}

	private EquipmentEntry bestPlain(AttackType type, String slot)
	{
		Map<String, EquipmentEntry> perSlot = bestPlain.computeIfAbsent(type, t -> new HashMap<>());
		if (!perSlot.containsKey(slot))
		{
			perSlot.put(slot, best(type, slot, e -> true));
		}
		return perSlot.get(slot);
	}

	/** Best owned dart for a blowpipe, or null. Darts are Thrown weapons whose name ends in "dart". */
	public EquipmentEntry bestDart()
	{
		return best(AttackType.RANGED, "weapon", SlotFiller::isDart);
	}

	static boolean isDart(EquipmentEntry e)
	{
		return e.getSlot().equals("weapon") && e.getCategory().equalsIgnoreCase("Thrown")
			&& lowerName(e).endsWith("dart");
	}

	/**
	 * Arrows for bows, bolts for crossbows, otherwise the best owned blessing: a weapon that
	 * fires nothing (melee, magic, thrown, and the crystal bows, which draw their own ammo)
	 * leaves the ammo slot free for a prayer bonus.
	 */
	private EquipmentEntry ammoFor(EquipmentEntry weapon, AttackType type)
	{
		String category = weapon.getCategory();
		if (type == AttackType.RANGED && category.equalsIgnoreCase("Bow") && !isAmmolessBow(weapon))
		{
			return best(type, "ammo", e -> lowerName(e).endsWith("arrow") || lowerName(e).endsWith("arrows"));
		}
		if (type == AttackType.RANGED && category.equalsIgnoreCase("Crossbow"))
		{
			return best(type, "ammo", e -> lowerName(e).contains("bolt"));
		}
		return best(type, "ammo", e -> lowerName(e).contains("blessing"));
	}

	/** Bows that need no ammunition: the crystal bow and the bow of Faerdhinen in every form. */
	static boolean isAmmolessBow(EquipmentEntry weapon)
	{
		String name = lowerName(weapon);
		return name.startsWith("crystal bow") || name.startsWith("bow of faerdhinen");
	}

	static String lowerName(EquipmentEntry e)
	{
		return e.getName().toLowerCase(Locale.ROOT);
	}

	/**
	 * Highest strength for the type, then highest accuracy, then highest prayer bonus (which
	 * decides between items with no offensive stats, such as blessings), then alphabetical
	 * name, then the base item over an alias (so "Avernic defender" beats "Avernic defender
	 * (Locked)"), then the lower id. The order is total so results are deterministic.
	 */
	static Comparator<EquipmentEntry> preference(AttackType type)
	{
		return PREFERENCE.get(type);
	}

	/** Best owned item in the slot passing the filter by {@link #preference(AttackType)}, or null. */
	public EquipmentEntry best(AttackType type, String slot, Predicate<EquipmentEntry> filter)
	{
		Comparator<EquipmentEntry> order = preference(type);
		EquipmentEntry best = null;
		for (EquipmentEntry e : bySlot.getOrDefault(slot, List.of()))
		{
			if (!filter.test(e))
			{
				continue;
			}
			if (best == null || order.compare(e, best) > 0)
			{
				best = e;
			}
		}
		return best;
	}
}
