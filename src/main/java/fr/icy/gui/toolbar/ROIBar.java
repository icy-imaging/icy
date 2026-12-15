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

package fr.icy.gui.toolbar;

import fr.icy.Icy;
import fr.icy.extension.ExtensionLoader;
import fr.icy.extension.plugin.PluginDescriptor;
import fr.icy.extension.plugin.annotation_.IcyROIPlugin;
import fr.icy.extension.plugin.interface_.PluginROI;
import fr.icy.gui.component.button.IcyToggleButton;
import fr.icy.gui.listener.ActiveSequenceListener;
import fr.icy.gui.toolbar.button.ROIDrawButton;
import fr.icy.model.sequence.Sequence;
import fr.icy.model.sequence.SequenceEvent;
import fr.icy.system.thread.ThreadUtil;
import org.jetbrains.annotations.Contract;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.event.ActionListener;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.Set;
import java.util.logging.Logger;

import static fr.icy.shared.logging.CustomLevel.*;

/**
 * @author Thomas Musset
 */
public final class ROIBar extends IcyToolbar implements ExtensionLoader.ExtensionLoaderListener, ActiveSequenceListener {
    private static final Logger LOGGER = Logger.getLogger(ROIBar.class.getName());

    private @Nullable ROIDrawButton selected = null;
    private final ButtonGroup roiGroup = new ButtonGroup();
    private final ActionListener openClose;

    private final ArrayList<PluginDescriptor> roi2d = new ArrayList<>();
    private final ArrayList<PluginDescriptor> roi3d = new ArrayList<>();
    private final ArrayList<PluginDescriptor> roiTools = new ArrayList<>();

    private final Comparator<PluginDescriptor> comparator = (o1, o2) -> {
        final IcyROIPlugin ao1 = o1.getPluginClass().getAnnotation(IcyROIPlugin.class);
        final IcyROIPlugin ao2 = o2.getPluginClass().getAnnotation(IcyROIPlugin.class);

        if (ao1 == null || ao2 == null)
            return 0;

        return Integer.compare(ao1.nbPoints().ordinal(), ao2.nbPoints().ordinal());
    };

    private static final @NonNull ROIBar INSTANCE = new ROIBar();

    @Contract(pure = true)
    public static @NonNull ROIBar getInstance() {
        return INSTANCE;
    }

    /**
     * Creates a new toolbar; orientation defaults to <code>VERTICAL</code>.
     */
    private ROIBar() {
        super(VERTICAL, false);

        openClose = e -> {
            if (e.getSource() instanceof IcyToggleButton) {
                final Sequence seq = Icy.getMainInterface().getActiveSequence();
                if (seq != null && !seq.getSelectedROIs().isEmpty())
                    seq.setSelectedROI(null);

                if (selected == null || !selected.equals(e.getSource())) {
                    selected = (ROIDrawButton) e.getSource();
                }
                else if (selected.equals(e.getSource())) {
                    roiGroup.clearSelection();
                    selected = null;
                }
            }
        };

        if (!ExtensionLoader.isLoading())
            reloadPlugins();

        ExtensionLoader.addListener(this);
        Icy.getMainInterface().addActiveSequenceListener(this);
    }

    private void reloadPlugins() {
        this.invalidate();

        ThreadUtil.invokeLater(() -> {
            roiGroup.clearSelection();
            Enumeration<AbstractButton> buttons = roiGroup.getElements();
            while (buttons.hasMoreElements())
                roiGroup.remove(buttons.nextElement());
            ROIBar.this.removeAll();

            roi2d.clear();
            roi3d.clear();
            roiTools.clear();

            final Set<PluginDescriptor> plugins = ExtensionLoader.getPlugins(PluginROI.class);
            for (final PluginDescriptor plugin : plugins) {
                if (!(plugin.isAnnotated(IcyROIPlugin.class))) {
                    if (LOGGER.isLoggable(WARNING))
                        LOGGER.log(WARNING, "Plugin ROI [" + plugin.getClassName() + "] doesn't have 'IcyROIPlugin' annotation.");
                    continue;
                }

                final IcyROIPlugin icyROIPlugin = plugin.getPluginClass().getAnnotation(IcyROIPlugin.class);
                if (icyROIPlugin == null)
                    continue;
                switch (icyROIPlugin.type()) {
                    case TOOL -> roiTools.add(plugin);
                    case ROI2D -> roi2d.add(plugin);
                    case ROI3D -> roi3d.add(plugin);
                }
            }

            if (!roi2d.isEmpty()) {
                roi2d.sort(comparator);

                ROIBar.this.add(new JLabel(" 2D"));

                for (final PluginDescriptor pl : roi2d) {
                    final ROIDrawButton drawButton = new ROIDrawButton(pl);
                    roiGroup.add(drawButton);
                    ROIBar.this.add(drawButton);
                }

                ROIBar.this.addSeparator();
            }

            if (!roi3d.isEmpty()) {
                roi3d.sort(comparator);

                ROIBar.this.add(new JLabel(" 3D"));

                for (final PluginDescriptor pl : roi3d) {
                    final ROIDrawButton drawButton = new ROIDrawButton(pl);
                    roiGroup.add(drawButton);
                    ROIBar.this.add(drawButton);
                }

                ROIBar.this.addSeparator();
            }

            if (!roiTools.isEmpty()) {
                for (final PluginDescriptor pl : roiTools) {
                    final ROIDrawButton drawButton = new ROIDrawButton(pl);
                    roiGroup.add(drawButton);
                    ROIBar.this.add(drawButton);
                }
            }

            buttons = roiGroup.getElements();
            while (buttons.hasMoreElements()) {
                final AbstractButton b = buttons.nextElement();
                if (b instanceof IcyToggleButton)
                    b.addActionListener(openClose);
                b.setEnabled(Icy.getMainInterface().getActiveSequence() != null);
            }

            ROIBar.this.revalidate();
        });
    }

    @Override
    public void extensionLoaderChanged(final ExtensionLoader.ExtensionLoaderEvent e) {
        reloadPlugins();
    }

    @Contract(pure = true)
    public @Nullable PluginDescriptor getROITool() {
        if (selected == null)
            return null;

        return selected.getPluginROI();
    }

    public void unselectROITool() {
        roiGroup.clearSelection();
        selected = null;
        final Sequence seq = Icy.getMainInterface().getActiveSequence();
        if (seq != null && !seq.getSelectedROIs().isEmpty())
            seq.setSelectedROI(null);
    }

    @Override
    public void sequenceActivated(final Sequence sequence) {
        final Enumeration<AbstractButton> buttons = roiGroup.getElements();
        while (buttons.hasMoreElements()) {
            final AbstractButton b = buttons.nextElement();
            b.setEnabled(sequence != null);
        }
    }

    @Contract(pure = true)
    @Override
    public void sequenceDeactivated(final Sequence sequence) {
        //
    }

    @Contract(pure = true)
    @Override
    public void activeSequenceChanged(final SequenceEvent event) {
        //
    }
}
