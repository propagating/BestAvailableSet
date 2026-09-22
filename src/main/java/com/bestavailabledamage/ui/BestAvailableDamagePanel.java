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
import com.bestavailabledamage.data.MonsterCatalog;
import com.bestavailabledamage.data.MonsterEntry;
import com.bestavailabledamage.data.StyleChoice;
import com.bestavailabledamage.storage.StorageType;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

public class BestAvailableDamagePanel extends PluginPanel
{
	/** What the panel needs from the plugin. Every callback is invoked on the EDT. */
	public interface Actions
	{
		void build(StyleChoice choice, MonsterEntry target, Consumer<List<Loadout>> onBuilt, Consumer<String> onStatus);

		void export(List<Loadout> loadouts, MonsterEntry target, Consumer<String> onStatus);

		boolean exportEnabled();
	}

	private static final int MAX_RESULTS = 15;
	public static final String EXPORT_DISABLED_TOOLTIP = "Enable 'Export to wiki calc' in the plugin settings";

	private final Actions actions;
	private final StorageHeader header = new StorageHeader();
	private final JComboBox<StyleChoice> attackType = new JComboBox<>(StyleChoice.values());
	private final JTextField search = new JTextField();
	private final DefaultListModel<MonsterEntry> resultsModel = new DefaultListModel<>();
	private final JList<MonsterEntry> results = new JList<>(resultsModel);
	private final JLabel target = new JLabel("Target: none");
	private final JButton buildButton = new JButton("Build loadouts");
	private final JPanel cards = new JPanel();
	private final JButton exportButton = new JButton("Open in wiki DPS calc");
	private final JLabel status = new JLabel(" ");
	private final JLabel pickerMessage = new JLabel(" ");
	private final JPanel attackTypeRow;
	private final JPanel searchRow;
	private final JScrollPane resultsScroll;

	private MonsterCatalog monsters;
	private MonsterEntry selected;
	private List<Loadout> loadouts = Collections.emptyList();
	// the style choice and target the current `loadouts` were built for; null when there is
	// nothing built (or it has been invalidated by a combo/selection change since the build)
	private StyleChoice builtType;
	private MonsterEntry builtTarget;

	// EDT-only re-entrancy guards: the panel's methods and every Actions callback run on
	// the Swing EDT, never concurrently with each other, so plain booleans are sufficient
	// here - no synchronisation is needed. They exist purely to stop a user from firing a
	// second build()/export() while the first one's callback hasn't landed yet.
	private boolean building;
	private boolean exporting;
	// set by export() when it had to build first; the build callback exports when this is true
	private boolean exportAfterBuild;

	public BestAvailableDamagePanel(Actions actions)
	{
		this.actions = actions;
		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		JPanel controls = new JPanel();
		controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
		controls.setBackground(ColorScheme.DARK_GRAY_COLOR);
		controls.setBorder(new EmptyBorder(6, 0, 6, 0));

		pickerMessage.setFont(FontManager.getRunescapeSmallFont());
		pickerMessage.setForeground(ColorScheme.PROGRESS_ERROR_COLOR);
		pickerMessage.setVisible(false);
		controls.add(pickerMessage);

		attackType.setRenderer(new DefaultListCellRenderer()
		{
			@Override
			public Component getListCellRendererComponent(JList<?> list, Object value, int index,
				boolean isSelected, boolean cellHasFocus)
			{
				super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
				setText(((StyleChoice) value).label());
				return this;
			}
		});
		attackType.addActionListener(e -> clearBuiltState());
		attackTypeRow = labelled("Style", attackType);
		controls.add(attackTypeRow);

		search.setToolTipText("Type part of a monster name");
		search.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				refreshResults();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				refreshResults();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				refreshResults();
			}
		});
		searchRow = labelled("Target", search);
		controls.add(searchRow);

		results.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		results.setVisibleRowCount(6);
		results.setCellRenderer(new DefaultListCellRenderer()
		{
			@Override
			public Component getListCellRendererComponent(JList<?> list, Object value, int index,
				boolean isSelected, boolean cellHasFocus)
			{
				super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
				MonsterEntry m = (MonsterEntry) value;
				setText(m.displayName() + "  (lvl " + m.getLevel() + ")");
				setFont(FontManager.getRunescapeSmallFont());
				return this;
			}
		});
		results.addListSelectionListener(e ->
		{
			if (!e.getValueIsAdjusting() && results.getSelectedValue() != null)
			{
				MonsterEntry newSelection = results.getSelectedValue();
				if (selected != newSelection)
				{
					clearBuiltState();
				}
				selected = newSelection;
				target.setText("Target: " + selected.displayName());
				updateBuildEnabled();
			}
		});
		resultsScroll = new JScrollPane(results);
		resultsScroll.setPreferredSize(new Dimension(PluginPanel.PANEL_WIDTH - 20, 110));
		controls.add(resultsScroll);

		target.setFont(FontManager.getRunescapeSmallFont());
		target.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		controls.add(target);

		buildButton.setEnabled(false);
		buildButton.addActionListener(e -> build());
		controls.add(buildButton);

		JPanel top = new JPanel(new BorderLayout());
		top.setBackground(ColorScheme.DARK_GRAY_COLOR);
		top.add(header, BorderLayout.NORTH);
		top.add(controls, BorderLayout.CENTER);
		add(top, BorderLayout.NORTH);

		cards.setLayout(new BoxLayout(cards, BoxLayout.Y_AXIS));
		cards.setBackground(ColorScheme.DARK_GRAY_COLOR);
		JScrollPane cardScroll = new JScrollPane(cards);
		cardScroll.setBorder(null);
		add(cardScroll, BorderLayout.CENTER);

		JPanel footer = new JPanel();
		footer.setLayout(new BoxLayout(footer, BoxLayout.Y_AXIS));
		footer.setBackground(ColorScheme.DARK_GRAY_COLOR);
		exportButton.addActionListener(e -> export());
		footer.add(exportButton);
		status.setFont(FontManager.getRunescapeSmallFont());
		status.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		footer.add(status);
		add(footer, BorderLayout.SOUTH);

		refreshExportState();
		setSearchEnabled(false, "Loading data...");
	}

	private static JPanel labelled(String text, Component field)
	{
		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setBackground(ColorScheme.DARK_GRAY_COLOR);
		JLabel label = new JLabel(text);
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		row.add(label, BorderLayout.WEST);
		row.add(field, BorderLayout.CENTER);
		return row;
	}

	public void setMonsterCatalog(MonsterCatalog catalog)
	{
		this.monsters = catalog;
		pickerMessage.setVisible(false);
		setPickerVisible(true);
		setSearchEnabled(true, "");
		status.setText(" ");
		refreshResults();
		revalidate();
		repaint();
	}

	public void setDataError(String message)
	{
		setPickerVisible(false);
		pickerMessage.setText(message);
		pickerMessage.setVisible(true);
		status.setText(message);
		updateBuildEnabled();
		revalidate();
		repaint();
	}

	/** Shows or hides the target picker (everything needed to pick a monster and build). */
	private void setPickerVisible(boolean visible)
	{
		attackTypeRow.setVisible(visible);
		searchRow.setVisible(visible);
		resultsScroll.setVisible(visible);
		target.setVisible(visible);
		buildButton.setVisible(visible);
		exportButton.setVisible(visible);
	}

	private void setSearchEnabled(boolean enabled, String message)
	{
		search.setEnabled(enabled);
		attackType.setEnabled(enabled);
		results.setEnabled(enabled);
		updateBuildEnabled();
		if (!message.isEmpty())
		{
			status.setText(message);
		}
	}

	public void setStorageStatus(Map<StorageType, Optional<Instant>> lastSeen)
	{
		header.update(lastSeen, Instant.now());
	}

	public void refreshExportState()
	{
		boolean configEnabled = actions.exportEnabled();
		exportButton.setEnabled(configEnabled && !exporting && !building && selected != null && monsters != null);
		exportButton.setToolTipText(configEnabled
			? "Build (if needed), create a share link and open it in your browser"
			: EXPORT_DISABLED_TOOLTIP);
	}

	private void refreshResults()
	{
		resultsModel.clear();
		if (monsters == null)
		{
			return;
		}
		for (MonsterEntry m : monsters.search(search.getText(), MAX_RESULTS))
		{
			resultsModel.addElement(m);
		}
	}

	/**
	 * Recomputes whether the Build button should be enabled. Every path that might make
	 * Build eligible (a new selection, the catalog finishing load, search state changes)
	 * routes through here so none of them can re-enable it while a build is in flight.
	 */
	private void updateBuildEnabled()
	{
		buildButton.setEnabled(selected != null && monsters != null && !building);
		refreshExportState();
	}

	/**
	 * Invalidates whatever was built: clears the cards and the export target, and disables
	 * Open until the user builds again. Called whenever the attack type or the selected
	 * target changes after a build, since either invalidates `loadouts`.
	 */
	private void clearBuiltState()
	{
		if (loadouts.isEmpty() && builtType == null && builtTarget == null)
		{
			return;
		}
		loadouts = Collections.emptyList();
		builtType = null;
		builtTarget = null;
		cards.removeAll();
		cards.revalidate();
		cards.repaint();
		refreshExportState();
		status.setText("Press Build loadouts or Open to refresh");
	}

	private void build()
	{
		if (selected == null || building)
		{
			return;
		}
		building = true;
		updateBuildEnabled();
		final StyleChoice type = (StyleChoice) attackType.getSelectedItem();
		final MonsterEntry buildTarget = selected;
		status.setText("Building...");
		actions.build(type, buildTarget, built ->
		{
			building = false;
			if (buildTarget != selected || type != attackType.getSelectedItem())
			{
				// the user changed the target or style while this build was on the client
				// thread; the listeners already cleared the cards, so showing these would
				// put the old target's loadouts under the new target's label
				exportAfterBuild = false;
				status.setText("Press Build loadouts or Open to refresh");
				updateBuildEnabled();
				return;
			}
			loadouts = built;
			builtType = type;
			builtTarget = buildTarget;
			cards.removeAll();
			if (built.isEmpty())
			{
				JLabel none = new JLabel("No " + type.weaponDescription() + " found in your storage");
				none.setFont(FontManager.getRunescapeSmallFont());
				none.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
				cards.add(none);
			}
			for (Loadout loadout : built)
			{
				cards.add(new LoadoutCard(loadout));
				cards.add(javax.swing.Box.createVerticalStrut(6));
			}
			cards.revalidate();
			cards.repaint();
			if (built.isEmpty())
			{
				status.setText(exportAfterBuild
					? "Nothing to export: no " + type.weaponDescription() + " found in your storage"
					: " ");
			}
			else
			{
				status.setText(built.size() + " loadout(s) for " + buildTarget.displayName());
			}
			updateBuildEnabled();
			if (exportAfterBuild)
			{
				exportAfterBuild = false;
				if (!built.isEmpty())
				{
					export();
				}
			}
		}, message ->
		{
			exportAfterBuild = false;
			building = false;
			status.setText(message);
			updateBuildEnabled();
		});
	}

	private void export()
	{
		if (exporting || building)
		{
			return;
		}
		boolean stale = loadouts.isEmpty() || builtType != attackType.getSelectedItem() || builtTarget != selected;
		if (stale)
		{
			if (selected == null)
			{
				return;
			}
			exportAfterBuild = true;
			build();
			return;
		}
		exporting = true;
		refreshExportState();
		status.setText("Creating share link...");
		final MonsterEntry exportTarget = builtTarget;
		actions.export(new ArrayList<>(loadouts), exportTarget, message ->
		{
			exporting = false;
			status.setText(message);
			refreshExportState();
		});
	}

	// test seams: the components a test drives and inspects, EDT only

	JTextField searchField()
	{
		return search;
	}

	JList<MonsterEntry> resultsList()
	{
		return results;
	}

	JComboBox<StyleChoice> styleCombo()
	{
		return attackType;
	}

	JButton buildButton()
	{
		return buildButton;
	}

	JPanel cardsPanel()
	{
		return cards;
	}

	String statusText()
	{
		return status.getText();
	}

	public void dispose()
	{
		cards.removeAll();
		resultsModel.clear();
		loadouts = Collections.emptyList();
		builtType = null;
		builtTarget = null;
		exportAfterBuild = false;
	}
}
