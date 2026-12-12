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

package com.reportdesk.gui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Regression guard for a binary incompatibility seen on Paper 1.21.11: that core turned {@code
 * InventoryView} from an abstract class into an interface, so calling {@code
 * getView().getTopInventory()} from a plugin compiled against 1.20.1 raises {@code
 * IncompatibleClassChangeError} at runtime. The GUI must use {@code InventoryEvent#getInventory()}
 * instead, which is a stable class-declared method whose semantics are exactly the top inventory.
 */
class GuiBinaryCompatibilityTest {

  @Test
  void guiHandlersNeverCallInventoryViewMethodsDirectly() throws IOException {
    for (Class<?> type : List.of(GuiClickListener.class, GuiService.class)) {
      byte[] bytes;
      try (InputStream stream = type.getResourceAsStream(type.getSimpleName() + ".class")) {
        assertNotNull(stream, "missing compiled class for " + type.getName());
        bytes = stream.readAllBytes();
      }

      // A class can only invoke a method whose name appears in its constant pool. If neither
      // handler refers to getTopInventory at all, the 1.20->1.21 class/interface switch cannot
      // affect them.
      String constantPool = new String(bytes, StandardCharsets.ISO_8859_1);
      assertFalse(
          constantPool.contains("getTopInventory"),
          type.getSimpleName() + " still calls InventoryView#getTopInventory directly");
      assertFalse(
          constantPool.contains("getBottomInventory"),
          type.getSimpleName() + " still calls InventoryView#getBottomInventory directly");
    }
  }

  /**
   * Regression guard for the report flow silently doing nothing on Paper/Folia 1.21:
   * {@code Enchantment.DURABILITY} was removed when enchantments became data-driven in 1.20.5.
   * Reading that static field compiles against the 1.20.1 API but throws {@link NoSuchFieldError}
   * at runtime on 1.21, which aborted {@code accentItem()} before {@code openInventory()} was ever
   * reached - so clicking a category in the report GUI appeared to do nothing.
   *
   * <p>Both the source (a readable message for a future maintainer) and the compiled constant pool
   * (which cannot be fooled by comments) are checked. The glow must be resolved by namespaced key.
   */
  @Test
  void guiNeverReadsRemovedEnchantmentStaticFields() throws IOException {
    Path source = Path.of("src/main/java/com/reportdesk/gui/GuiService.java");
    String java = Files.readString(source, StandardCharsets.UTF_8);

    // Strip comments first: the explanatory Javadoc itself names the removed field, and must not
    // be mistaken for a live reference.
    String code =
        java.replaceAll("/\\*[\\s\\S]*?\\*/", "").replaceAll("//[^\\r\\n]*", "");
    assertFalse(
        code.contains("Enchantment.DURABILITY"),
        "GuiService must not reference the removed Enchantment.DURABILITY static field");

    byte[] bytes;
    try (InputStream stream = GuiService.class.getResourceAsStream("GuiService.class")) {
      assertNotNull(stream, "missing compiled class for GuiService");
      bytes = stream.readAllBytes();
    }

    // A getstatic on the removed field would leave "DURABILITY" in the constant pool. Resolving
    // the glow by key leaves only the "unbreaking" key string, so this catches a bytecode-level
    // reintroduction even if the source text were rewritten to hide it.
    String constantPool = new String(bytes, StandardCharsets.ISO_8859_1);
    assertFalse(
        constantPool.contains("DURABILITY"),
        "GuiService bytecode still references a removed Enchantment static field");
  }
}
