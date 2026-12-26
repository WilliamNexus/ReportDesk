/*
 * ReportDesk - Enterprise-grade player reporting and evidence system.
 * Copyright (C) 2026 William
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published
 * by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package com.reportdesk.nativeform;

import java.util.List;
import java.util.Objects;

/**
 * Immutable, Bukkit-free description of a native custom dialog screen.
 *
 * <p>Text fields in this model are MiniMessage strings assembled by the service. Dynamic/user text
 * must be passed through {@link NativeFormSupport#escapeMm(String)} before being placed here. Button
 * {@code id}s are never interpreted from client text alone: the reflection bridge binds each button's
 * click callback directly to the action map entry for that button id.
 */
public final class NativeFormSpec {

  public enum ScreenKind {
    /** Inputs plus a row/columns of action buttons and an optional exit button. */
    FORM,
    /** A grid of action buttons with an optional exit button. */
    MENU,
    /** A simple notice dialog with one primary button. */
    NOTICE
  }

  public enum InputKind {
    TEXT,
    MULTILINE_TEXT,
    SINGLE_OPTION
  }

  /** One dropdown entry for a {@link InputKind#SINGLE_OPTION} input. */
  public record OptionSpec(String id, String label, boolean initial) {
    public OptionSpec {
      if (id == null || id.isBlank()) {
        throw new IllegalArgumentException("option id must not be blank");
      }
      label = label == null ? id : label;
    }

    public static OptionSpec of(String id, String label) {
      return new OptionSpec(id, label, false);
    }

    public static OptionSpec of(String id, String label, boolean initial) {
      return new OptionSpec(id, label, initial);
    }
  }

  /** One dialog input control. */
  public record InputSpec(
      String key,
      InputKind kind,
      String label,
      int width,
      String initial,
      int maxLength,
      int maxLines,
      Integer height,
      List<OptionSpec> options) {

    public InputSpec {
      Objects.requireNonNull(kind, "kind");
      if (key == null || key.isBlank()) {
        throw new IllegalArgumentException("input key must not be blank");
      }
      label = label == null ? key : label;
      if (width < 1) {
        throw new IllegalArgumentException("input width must be >= 1");
      }
      initial = initial == null ? "" : initial;
      maxLength = Math.max(1, maxLength);
      maxLines = Math.max(1, maxLines);
      options = options == null ? List.of() : List.copyOf(options);
      if (kind == InputKind.SINGLE_OPTION && options.isEmpty()) {
        throw new IllegalArgumentException("single_option input requires at least one option");
      }
    }

    public static InputSpec text(
        String key, String label, int width, String initial, int maxLength) {
      return new InputSpec(
          key, InputKind.TEXT, label, width, initial, maxLength, 1, null, List.of());
    }

    public static InputSpec multiline(
        String key,
        String label,
        int width,
        String initial,
        int maxLength,
        int maxLines,
        int height) {
      return new InputSpec(
          key,
          InputKind.MULTILINE_TEXT,
          label,
          width,
          initial,
          maxLength,
          maxLines,
          Math.max(1, height),
          List.of());
    }

    public static InputSpec singleOption(
        String key, String label, int width, List<OptionSpec> options) {
      return new InputSpec(
          key, InputKind.SINGLE_OPTION, label, width, "", 1, 1, null, options);
    }
  }

  /** One clickable dialog button. Its {@code id} maps to a server-side action closure. */
  public record ButtonSpec(String id, String label, String tooltip, int width) {
    public ButtonSpec {
      if (id == null || id.isBlank()) {
        throw new IllegalArgumentException("button id must not be blank");
      }
      label = label == null ? id : label;
      tooltip = tooltip == null ? "" : tooltip;
      width = Math.max(1, width);
    }

    public static ButtonSpec of(String id, String label) {
      return new ButtonSpec(id, label, "", 150);
    }
  }

  /** A complete dialog screen description. */
  public record DialogSpec(
      ScreenKind kind,
      String title,
      List<String> bodyLines,
      List<InputSpec> inputs,
      List<ButtonSpec> buttons,
      ButtonSpec exitButton,
      boolean canCloseWithEscape,
      int columns) {

    public DialogSpec {
      Objects.requireNonNull(kind, "kind");
      if (title == null || title.isBlank()) {
        throw new IllegalArgumentException("dialog title must not be blank");
      }
      bodyLines = bodyLines == null ? List.of() : List.copyOf(bodyLines);
      inputs = inputs == null ? List.of() : List.copyOf(inputs);
      buttons = buttons == null ? List.of() : List.copyOf(buttons);
      columns = Math.max(1, columns);
      if (kind == ScreenKind.FORM && buttons.isEmpty()) {
        throw new IllegalArgumentException("FORM dialog requires at least one action button");
      }
    }

    public static DialogSpec form(
        String title,
        List<String> bodyLines,
        List<InputSpec> inputs,
        List<ButtonSpec> buttons,
        ButtonSpec exitButton) {
      return new DialogSpec(
          ScreenKind.FORM, title, bodyLines, inputs, buttons, exitButton, true, 2);
    }

    public static DialogSpec menu(
        String title,
        List<String> bodyLines,
        List<ButtonSpec> buttons,
        ButtonSpec exitButton,
        int columns) {
      return new DialogSpec(
          ScreenKind.MENU, title, bodyLines, List.of(), buttons, exitButton, true, columns);
    }

    public static DialogSpec notice(String title, List<String> bodyLines, ButtonSpec button) {
      List<ButtonSpec> buttons =
          button == null ? List.of(ButtonSpec.of("close", "OK")) : List.of(button);
      return new DialogSpec(
          ScreenKind.NOTICE, title, bodyLines, List.of(), buttons, null, true, 1);
    }
  }

  private NativeFormSpec() {}
}
