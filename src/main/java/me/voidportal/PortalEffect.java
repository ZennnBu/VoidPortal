package me.voidportal;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;

import java.util.Locale;

public final class PortalEffect {
    private PortalEffect() {}

    public static void spawn(Location center, long tick) {
        spawn(center, tick, 1.4, 0.65, 64, "bright_green");
    }

    public static void spawn(Location center, long tick, double outerRadius,
                             double innerRadius, int particleCount) {
        spawn(center, tick, outerRadius, innerRadius, particleCount, "bright_green");
    }

    public static void spawn(Location center, long tick, double outerRadius,
                             double innerRadius, int particleCount, String glowColor) {
        spawn(center, tick, outerRadius, innerRadius, particleCount, glowColor, "vortex");
    }

    public static void spawn(Location center, long tick, double outerRadius,
                             double innerRadius, int particleCount, String glowColor, String style) {
        if (center == null || center.getWorld() == null) return;
        World world = center.getWorld();
        double width = clamp(outerRadius, 0.8, 6.0);
        double inner = clamp(innerRadius, 0.2, Math.max(0.25, width - 0.15));
        int count = (int) clamp(particleCount, 24, 160);
        Color selected = "rainbow".equalsIgnoreCase(style)
                ? hsv((tick % 360L) / 360.0F) : getColor(glowColor);
        Particle.DustOptions rim = new Particle.DustOptions(selected, 2.0F);
        Particle.DustOptions core = new Particle.DustOptions(Color.fromRGB(170, 255, 205), 1.45F);
        Particle.DustOptions white = new Particle.DustOptions(Color.fromRGB(235, 255, 242), 1.0F);

        // Compact upright oval portal, centered one block above its saved location.
        for (int i = 0; i < count; i++) {
            double angle = Math.PI * 2.0 * i / count;
            double pulse = Math.sin(tick * 0.08 + angle * 4.0) * 0.035;
            double x = Math.cos(angle) * (width + pulse);
            double y = Math.sin(angle) * 1.15;
            Location point = center.clone().add(x, y, 0);
            world.spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, rim);
            if (i % 5 == 0) {
                world.spawnParticle(Particle.END_ROD, point, 1, 0.015, 0.025, 0.015, 0);
            }
            if (i % 12 == 0) {
                world.spawnParticle(Particle.ELECTRIC_SPARK, point, 2, 0.04, 0.08, 0.04, 0.01);
            }
        }

        String selectedStyle = style == null ? "vortex" : style.toLowerCase(Locale.ROOT);
        if (selectedStyle.equals("energy")) {
            for (int i = 0; i < 48; i++) {
                double a = Math.PI * 2 * i / 48.0 + tick * 0.035;
                Location point = center.clone().add(Math.cos(a) * inner, Math.sin(a) * 0.95, 0.025);
                world.spawnParticle(Particle.END_ROD, point, 1, 0.01, 0.02, 0.01, 0);
            }
        } else if (selectedStyle.equals("lightning")) {
            for (int i = 0; i < 12; i++) {
                double y = -1.0 + i * 0.17;
                double x = Math.sin(tick * 0.11 + i * 2.4) * inner;
                world.spawnParticle(Particle.ELECTRIC_SPARK, center.clone().add(x, y, 0.03), 3, 0.08, 0.12, 0.03, 0.02);
            }
        } else if (selectedStyle.equals("galaxy")) {
            for (int i = 0; i < 40; i++) {
                double a = i * 0.48 + tick * 0.025;
                double r = inner * (i / 40.0);
                world.spawnParticle(Particle.PORTAL, center.clone().add(Math.cos(a) * r, Math.sin(a) * r * 0.9, 0.02), 2, 0.02, 0.03, 0.02, 0.01);
            }
        }

        // Bright rotating inner spiral.
        for (int i = 0; i < 30; i++) {
            double progress = i / 30.0;
            double angle = progress * Math.PI * 6.0 + tick * 0.045;
            double radius = progress * inner;
            Location point = center.clone().add(
                    Math.cos(angle) * radius,
                    Math.sin(angle) * radius * 0.82,
                    0.015
            );
            world.spawnParticle(Particle.PORTAL, point, 1, 0.015, 0.025, 0.015, 0.01);
            if (i % 3 == 0) {
                world.spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, core);
            }
            if (i % 10 == 0) {
                world.spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, white);
            }
        }

        // A few drifting green motes keep the portal visibly alive without heavy particle spam.
        for (int i = 0; i < 6; i++) {
            double angle = tick * 0.035 + i * Math.PI / 3.0;
            Location mote = center.clone().add(
                    Math.cos(angle) * (width + 0.18),
                    Math.sin(angle) * 1.25,
                    0.02
            );
            world.spawnParticle(Particle.HAPPY_VILLAGER, mote, 1, 0.02, 0.03, 0.02, 0);
        }
    }

    private static Color hsv(float hue) {
        float h = (hue - (float) Math.floor(hue)) * 6.0F;
        int sector = (int) h;
        float f = h - sector;
        float q = 1.0F - f;
        return switch (sector % 6) {
            case 0 -> Color.fromRGB(255, Math.round(f * 255), 0);
            case 1 -> Color.fromRGB(Math.round(q * 255), 255, 0);
            case 2 -> Color.fromRGB(0, 255, Math.round(f * 255));
            case 3 -> Color.fromRGB(0, Math.round(q * 255), 255);
            case 4 -> Color.fromRGB(Math.round(f * 255), 0, 255);
            default -> Color.fromRGB(255, 0, Math.round(q * 255));
        };
    }

    public static Color getColor(String name) {
        if (name == null) return Color.fromRGB(35, 255, 105);
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "black" -> Color.fromRGB(0, 0, 0);
            case "dark_blue" -> Color.fromRGB(0, 0, 170);
            case "dark_green" -> Color.fromRGB(0, 170, 0);
            case "dark_aqua" -> Color.fromRGB(0, 170, 170);
            case "dark_red" -> Color.fromRGB(170, 0, 0);
            case "dark_purple" -> Color.fromRGB(170, 0, 170);
            case "gold" -> Color.fromRGB(255, 170, 0);
            case "gray" -> Color.fromRGB(170, 170, 170);
            case "dark_gray" -> Color.fromRGB(85, 85, 85);
            case "blue" -> Color.fromRGB(85, 85, 255);
            case "green", "bright_green" -> Color.fromRGB(35, 255, 105);
            case "aqua" -> Color.fromRGB(85, 255, 255);
            case "red" -> Color.fromRGB(255, 85, 85);
            case "light_purple" -> Color.fromRGB(255, 85, 255);
            case "yellow" -> Color.fromRGB(255, 255, 85);
            case "white" -> Color.fromRGB(255, 255, 255);
            default -> Color.fromRGB(35, 255, 105);
        };
    }

    public static void spawnActivation(Location center, double radius) {
        if (center == null || center.getWorld() == null) return;
        World world = center.getWorld();
        double r = clamp(radius, 0.5, 6.0);
        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(90, 255, 145), 1.8F);
        for (int i = 0; i < 36; i++) {
            double angle = Math.PI * 2.0 * i / 36.0;
            Location point = center.clone().add(Math.cos(angle) * r, 0.8 + Math.sin(angle) * 0.8, 0);
            world.spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, dust);
        }
        world.spawnParticle(Particle.FLASH, center.clone().add(0, 1.0, 0), 1);
    }

    public static void spawnOpening(Location center, long tick, double radius) {
        if (center == null || center.getWorld() == null) return;
        World world = center.getWorld();
        double progress = Math.min(1.0, tick / 40.0);
        double current = Math.max(0.15, clamp(radius, 0.5, 6.0) * progress);
        for (int i = 0; i < 32; i++) {
            double angle = Math.PI * 2.0 * i / 32.0 + tick * 0.04;
            Location point = center.clone().add(Math.cos(angle) * current,
                    Math.sin(angle) * 1.0, 0);
            world.spawnParticle(Particle.END_ROD, point, 1, 0.02, 0.03, 0.02, 0);
            world.spawnParticle(Particle.PORTAL, point, 1, 0.03, 0.04, 0.03, 0.01);
        }
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(value, max));
    }
}
