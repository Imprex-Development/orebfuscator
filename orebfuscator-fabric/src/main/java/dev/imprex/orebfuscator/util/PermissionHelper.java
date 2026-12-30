package dev.imprex.orebfuscator.util;

import dev.imprex.orebfuscator.PermissionRequirements;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import org.jspecify.annotations.NullMarked;

@NullMarked
public class PermissionHelper {

  public static boolean has(PermissionContextOwner owner, PermissionRequirements requirements) {
    var operatorLevel = requirements.operatorLevel();
    if (operatorLevel.isPresent()) {
      var requiredLevel = PermissionLevel.byId(operatorLevel.getAsInt());
      var permissionLevel = owner.getPermissionContext().permissionLevel();
      if (permissionLevel.isEqualOrHigherThan(requiredLevel)) {
        return true;
      }
    }

    var permission = requirements.permission().orElse(null);
    if (permission == null) {
      return false;
    }

    String identifier = permission.startsWith("orebfuscator.")
        ? "orebfuscator:" + permission.substring("orebfuscator.".length())
        : permission;
    return owner.checkPermission(Identifier.parse(identifier), false);
  }
}
