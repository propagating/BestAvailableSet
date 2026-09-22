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

import com.bestavailabledamage.data.EquipmentEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntUnaryOperator;
import lombok.extern.slf4j.Slf4j;

/**
 * The best plain build using only items each at or under the configured GE price (the cap is
 * per item, not for the whole set). A price of 0 (untradeable, or not priced yet this
 * session) counts as within the cap.
 */
@Slf4j
public class BudgetBuild implements GuaranteedBuild
{
	@Override
	public List<Loadout> make(BuildContext ctx)
	{
		BuildOptions options = ctx.getOptions();
		if (!options.isBudgetBuild())
		{
			return List.of();
		}
		int cap = options.getBudgetMaxPrice();
		List<EquipmentEntry> cheap = new ArrayList<>();
		int[] failures = {0};
		for (EquipmentEntry e : ctx.getOwned())
		{
			if (price(options.getItemPrice(), e.getId(), failures) <= cap)
			{
				cheap.add(e);
			}
		}
		if (failures[0] > 0)
		{
			log.debug("{} of {} item price lookups failed; treated as free", failures[0], ctx.getOwned().size());
		}
		if (!pricesUsable(failures[0], ctx.getOwned().size()))
		{
			return List.of();
		}
		List<Loadout> plain = ctx.getBuilder().plainLoadouts(cheap, ctx.getType(), ctx.getTarget(), ctx.getMagicLevel());
		if (plain.isEmpty())
		{
			return List.of();
		}
		Loadout base = plain.get(0);
		String reason = "Budget, under " + formatGp(cap) + " per item";
		return List.of(base.guaranteed(reason));
	}

	/**
	 * Whether the budget card is worth showing after {@code failures} of {@code total} price
	 * lookups threw. A failed lookup is treated as free, so with enough failures the "budget"
	 * card is really just the top plain build under a misleading label.
	 *
	 * TODO(ryan): choose the policy. Options: always show (today's behaviour); hide when any
	 * lookup failed (strict: one flaky id hides a useful card); hide when every lookup failed
	 * (only the wholesale outage case, e.g. prices not loaded yet); or a ratio. Update
	 * BudgetBuildTest.priceLookupFailuresCountAsFree to match.
	 */
	static boolean pricesUsable(int failures, int total)
	{
		return true;
	}

	private static int price(IntUnaryOperator lookup, int id, int[] failures)
	{
		try
		{
			return Math.max(0, lookup.applyAsInt(id));
		}
		catch (RuntimeException e)
		{
			failures[0]++;
			return 0;
		}
	}

	/** 100000 → "100k", 2000000 → "2m", 2500000 → "2.5m", 1234567 → "1.23m", 1500 → "1500 gp". */
	static String formatGp(int gp)
	{
		if (gp >= 1_000_000)
		{
			if (gp % 1_000_000 == 0)
			{
				return (gp / 1_000_000) + "m";
			}
			// two decimals, trailing zeros dropped: 2.50 → 2.5, 1.05 stays, 2.00 (rounded) → 2
			String millions = String.format(Locale.ROOT, "%.2f", gp / 1_000_000.0);
			return millions.replaceFirst("\\.?0+$", "") + "m";
		}
		if (gp >= 1_000 && gp % 1_000 == 0)
		{
			return (gp / 1_000) + "k";
		}
		return gp + " gp";
	}
}
