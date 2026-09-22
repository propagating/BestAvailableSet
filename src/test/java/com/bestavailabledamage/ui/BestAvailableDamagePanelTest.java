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
package com.bestavailabledamage.ui;

import com.bestavailabledamage.build.Loadout;
import com.bestavailabledamage.data.AttackType;
import com.bestavailabledamage.data.CombatStyle;
import com.bestavailabledamage.data.MonsterCatalogTest;
import com.bestavailabledamage.data.MonsterEntry;
import com.bestavailabledamage.data.StyleChoice;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class BestAvailableDamagePanelTest
{
	/** Captures the build callback so the test decides when the build "finishes". */
	private static class FakeActions implements BestAvailableDamagePanel.Actions
	{
		MonsterEntry target;
		Consumer<List<Loadout>> onBuilt;

		@Override
		public void build(StyleChoice choice, MonsterEntry target, Consumer<List<Loadout>> onBuilt, Consumer<String> onStatus)
		{
			this.target = target;
			this.onBuilt = onBuilt;
		}

		@Override
		public void export(List<Loadout> loadouts, MonsterEntry target, Consumer<String> onStatus)
		{
		}

		@Override
		public boolean exportEnabled()
		{
			return false;
		}
	}

	private static Loadout loadout()
	{
		return new Loadout("Ghrazi rapier", new CombatStyle("Lunge", AttackType.STAB, "Aggressive"),
			new LinkedHashMap<>(), null, null, false, null);
	}

	private static void onEdt(Runnable test) throws Exception
	{
		SwingUtilities.invokeAndWait(test);
	}

	@Test
	public void showsCardsWhenTheSelectionIsUnchangedSinceTheBuildStarted() throws Exception
	{
		onEdt(() ->
		{
			FakeActions actions = new FakeActions();
			BestAvailableDamagePanel panel = new BestAvailableDamagePanel(actions);
			panel.setMonsterCatalog(MonsterCatalogTest.fixture());
			panel.searchField().setText("vork");
			panel.resultsList().setSelectedIndex(0);
			panel.buildButton().doClick();
			assertNotNull(actions.onBuilt);

			actions.onBuilt.accept(List.of(loadout()));
			// one card plus its spacing strut
			assertEquals(2, panel.cardsPanel().getComponentCount());
			assertEquals("1 loadout(s) for " + actions.target.displayName(), panel.statusText());
			assertTrue(panel.buildButton().isEnabled());
		});
	}

	@Test
	public void dropsResultsOfABuildStartedForAnotherTarget() throws Exception
	{
		onEdt(() ->
		{
			FakeActions actions = new FakeActions();
			BestAvailableDamagePanel panel = new BestAvailableDamagePanel(actions);
			panel.setMonsterCatalog(MonsterCatalogTest.fixture());
			panel.searchField().setText("vork");
			panel.resultsList().setSelectedIndex(0);
			panel.buildButton().doClick();
			MonsterEntry first = actions.target;

			// the user picks the other Vorkath while the first build is still on the client thread
			panel.resultsList().setSelectedIndex(1);
			actions.onBuilt.accept(List.of(loadout()));

			assertEquals(0, panel.cardsPanel().getComponentCount());
			assertSame(first, actions.target);
			assertTrue("Build must re-enable so the new target can be built", panel.buildButton().isEnabled());
		});
	}

	@Test
	public void dropsResultsOfABuildStartedForAnotherStyle() throws Exception
	{
		onEdt(() ->
		{
			FakeActions actions = new FakeActions();
			BestAvailableDamagePanel panel = new BestAvailableDamagePanel(actions);
			panel.setMonsterCatalog(MonsterCatalogTest.fixture());
			panel.searchField().setText("vork");
			panel.resultsList().setSelectedIndex(0);
			panel.buildButton().doClick();

			panel.styleCombo().setSelectedIndex(1);
			actions.onBuilt.accept(List.of(loadout()));

			assertEquals(0, panel.cardsPanel().getComponentCount());
			assertTrue(panel.buildButton().isEnabled());
		});
	}
}
