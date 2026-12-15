/*
 * Copyright (c) 2010-2026. Institut Pasteur.
 *
 * This file is part of Icy.
 * Icy is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Icy is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Icy. If not, see <https://www.gnu.org/licenses/>.
 */

package fr.icy.gui.menu;

import fr.icy.extension.ExtensionLoader;
import fr.icy.extension.plugin.PluginDescriptor;
import fr.icy.gui.action.GeneralActions;
import fr.icy.gui.action.PreferencesActions;
import fr.icy.gui.component.icon.IcySVG;
import fr.icy.gui.component.menu.IcyMenu;
import fr.icy.gui.component.menu.IcyMenuItem;
import fr.icy.gui.component.menu.IcyPluginMenuItem;
import org.jetbrains.annotations.Contract;

import javax.swing.*;
import java.util.*;

/**
 * @author Thomas Musset
 */
public final class ApplicationMenuPlugins extends AbstractApplicationMenu {
    private static volatile ApplicationMenuPlugins instance = null;

    @Contract(pure = true)
    public static synchronized ApplicationMenuPlugins getInstance() {
        if (instance == null)
            instance = new ApplicationMenuPlugins();
        return instance;
    }

    //private final IcyMenuItem itemPluginsSettings;
    private final IcyMenuItem itemPluginsReload;
    //private final IcyMenuItem itemCatalog;
    //private final IcyTextFieldHint itemPluginSearch;

    private final Map<String, JMenu> categoryMenuMap;

    private ApplicationMenuPlugins() {
        super("Plugins");

        //itemPluginsSettings = new IcyMenuItem(PreferencesActions.pluginPreferencesAction, IcySVG.SETTINGS);
        itemPluginsReload = new IcyMenuItem(GeneralActions.reloadPluginsAction, IcySVG.REPEAT);
        itemPluginsReload.addActionListener(e -> setEnabled(false));
        //itemCatalog = new IcyMenuItem(GeneralActions.catalogAction, IcySVG.WIDGETS);

        categoryMenuMap = new TreeMap<>();

        //itemPluginSearch = new IcyTextFieldHint(SVGIcon.SEARCH, "Search Plugin…");
        //itemPluginSearch.setEnabled(false);

        // wait for plugin reload
        setEnabled(false);

        addPluginLoaderListener();

        if (!ExtensionLoader.isLoading())
            reloadPluginsMenu();
    }

    private void reloadPluginsMenu() {
        setEnabled(false);
        SwingUtilities.invokeLater(() -> {
            categoryMenuMap.clear();
            removeAll();

            //add(itemPluginsSettings);
            add(itemPluginsReload);
            //add(itemCatalog);
            //add(itemPluginSearch);

            final List<PluginDescriptor> plugins = ExtensionLoader.getActionablePluginsAlphabetical();

            addSeparator();

            if (plugins.isEmpty()) {
                final JMenuItem noPluginsMenuItem = new JMenuItem("No extensions found");
                noPluginsMenuItem.setEnabled(false);
                noPluginsMenuItem.setFocusable(false);
                add(noPluginsMenuItem);
                setEnabled(true);
                return;
            }

            for (final PluginDescriptor descriptor : plugins) {
                final String category = descriptor.getCategory();

                final JMenu menu = getOrCreateCategoryMenu(category);
                final IcyPluginMenuItem itemPlugin = new IcyPluginMenuItem(descriptor);
                if (!descriptor.getDescription().isBlank())
                    itemPlugin.setToolTipText("<html>" + descriptor.getDescription() + "</html>");
                menu.add(itemPlugin);
            }

            for (final String menu : categoryMenuMap.keySet()) {
                if (!menu.contains("/"))
                    add(categoryMenuMap.get(menu));
            }

            setEnabled(true);
        });
    }

    @Override
    public void extensionLoaderChanged(final ExtensionLoader.ExtensionLoaderEvent e) {
        reloadPluginsMenu();
    }

    private JMenu getOrCreateCategoryMenu(final String category) {
        if (categoryMenuMap.containsKey(category.toLowerCase(Locale.getDefault()))) {
            return categoryMenuMap.get(category.toLowerCase(Locale.getDefault()));
        }
        else {
            if (category.contains("/")) {
                final String[] cs = category.split("/");
                final String c = cs[cs.length - 1];
                final JMenu menu = new IcyMenu(c, IcySVG.FOLDER);
                final JMenu parent = getOrCreateCategoryMenu(String.join("/", Arrays.copyOf(cs, cs.length - 1)));
                parent.add(menu);
                categoryMenuMap.put(category.toLowerCase(Locale.getDefault()), menu);
                return menu;
            }
            else {
                final JMenu menu = new IcyMenu(category, IcySVG.FOLDER);
                categoryMenuMap.put(category.toLowerCase(Locale.getDefault()), menu);
                return menu;
            }
        }
    }
}
