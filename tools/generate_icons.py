"""Generate launcher icons for the Pomora app (legacy webp resources).

The adaptive foreground in drawable/ic_launcher_foreground.xml remains the
source of truth for API 26+. This script mirrors that artwork for legacy
mipmap densities and creates matching round icons.
"""

from pathlib import Path

from PIL import Image, ImageDraw

# Anchored to this script's own location (tools/ -> repo root -> app/src/main/res)
# so the repository can be moved to another drive or folder without breaking.
ROOT = Path(__file__).resolve().parents[1] / "app" / "src" / "main" / "res"

RED = (229, 72, 77, 255)
PINK = (255, 184, 180, 255)
WHITE = (255, 248, 246, 255)
LEAF_LEFT = (151, 196, 89, 255)
LEAF_RIGHT = (117, 183, 152, 255)

DENSITIES = {
    "mdpi": 48,
    "hdpi": 72,
    "xhdpi": 96,
    "xxhdpi": 144,
    "xxxhdpi": 192,
}

# Adaptive icons are authored on a 108dp canvas, while launchers normally
# display the central 72dp. Legacy raster icons use that same visible window
# so the launcher icon and the in-app about icon keep their proportions.
VISIBLE_SIZE = 72.0
VISIBLE_ORIGIN = 18.0


def cubic_points(
    p0: tuple[float, float],
    p1: tuple[float, float],
    p2: tuple[float, float],
    p3: tuple[float, float],
    steps: int = 32,
) -> list[tuple[float, float]]:
    points = []
    for index in range(steps + 1):
        t = index / steps
        u = 1.0 - t
        x = u**3 * p0[0] + 3 * u**2 * t * p1[0] + 3 * u * t**2 * p2[0] + t**3 * p3[0]
        y = u**3 * p0[1] + 3 * u**2 * t * p1[1] + 3 * u * t**2 * p2[1] + t**3 * p3[1]
        points.append((x, y))
    return points


def draw_icon(size: int, round_shape: bool) -> Image.Image:
    """Draw the selected A icon with the same geometry as the adaptive vector."""
    supersample = 4
    canvas_size = size * supersample
    unit = canvas_size / VISIBLE_SIZE

    def x(value: float) -> float:
        return (value - VISIBLE_ORIGIN) * unit

    def y(value: float) -> float:
        return (value - VISIBLE_ORIGIN) * unit

    def length(value: float) -> float:
        return value * unit

    image = Image.new("RGBA", (canvas_size, canvas_size), (0, 0, 0, 0))
    mask = Image.new("L", (canvas_size, canvas_size), 0)
    mask_draw = ImageDraw.Draw(mask)

    if round_shape:
        mask_draw.ellipse((0, 0, canvas_size - 1, canvas_size - 1), fill=255)
    else:
        radius = int(canvas_size * 0.22)
        mask_draw.rounded_rectangle(
            (0, 0, canvas_size - 1, canvas_size - 1), radius=radius, fill=255
        )

    background = Image.new("RGBA", (canvas_size, canvas_size), RED)
    image.alpha_composite(Image.composite(background, Image.new("RGBA", image.size), mask))

    draw = ImageDraw.Draw(image)
    center_x = x(54.0)
    center_y = y(59.0)
    ring_radius = length(22.0)
    ring_stroke = length(5.5)
    ring_outer = ring_radius + ring_stroke / 2

    ring_box = (
        center_x - ring_outer,
        center_y - ring_outer,
        center_x + ring_outer,
        center_y + ring_outer,
    )
    draw.ellipse(ring_box, outline=WHITE, width=round(ring_stroke))
    draw.arc(
        ring_box,
        start=-90,
        end=-45,
        fill=PINK,
        width=round(ring_stroke),
    )

    left_leaf = cubic_points(
        (x(53.6), y(34.3)),
        (x(49.2), y(34.7)),
        (x(45.2), y(32.0)),
        (x(45.5), y(26.8)),
    ) + cubic_points(
        (x(45.5), y(26.8)),
        (x(50.9), y(26.1)),
        (x(54.7), y(29.2)),
        (x(55.6), y(33.7)),
    )
    right_leaf = cubic_points(
        (x(56.0), y(33.5)),
        (x(58.2), y(28.8)),
        (x(63.0), y(26.8)),
        (x(67.4), y(28.8)),
    ) + cubic_points(
        (x(67.4), y(28.8)),
        (x(66.6), y(33.2)),
        (x(62.4), y(36.0)),
        (x(56.0), y(34.5)),
    )
    draw.polygon(left_leaf, fill=LEAF_LEFT)
    draw.polygon(right_leaf, fill=LEAF_RIGHT)

    hand_width = round(length(4.5))
    draw.line(
        ((center_x, center_y), (x(65.0), y(48.0))),
        fill=WHITE,
        width=hand_width,
    )
    draw.ellipse(
        (
            center_x - hand_width / 2,
            center_y - hand_width / 2,
            center_x + hand_width / 2,
            center_y + hand_width / 2,
        ),
        fill=WHITE,
    )
    dot_radius = length(3.8)
    draw.ellipse(
        (
            center_x - dot_radius,
            center_y - dot_radius,
            center_x + dot_radius,
            center_y + dot_radius,
        ),
        fill=WHITE,
    )

    return image.resize((size, size), Image.LANCZOS)


def main() -> None:
    for density, size in DENSITIES.items():
        out_dir = ROOT / f"mipmap-{density}"
        out_dir.mkdir(parents=True, exist_ok=True)
        draw_icon(size, round_shape=False).save(
            out_dir / "ic_launcher.webp", "WEBP", quality=95, method=6
        )
        draw_icon(size, round_shape=True).save(
            out_dir / "ic_launcher_round.webp", "WEBP", quality=95, method=6
        )
        print(f"wrote {density}: {size}x{size}")


if __name__ == "__main__":
    main()
