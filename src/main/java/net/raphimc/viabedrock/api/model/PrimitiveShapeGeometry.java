/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2026 RK_01/RaphiMC and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package net.raphimc.viabedrock.api.model;

import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ScriptModuleMinecraft_ScriptPrimitiveShapeType;
import net.raphimc.viabedrock.protocol.model.Position3f;

import java.util.Arrays;

/**
 * The line list that native Bedrock 1.26.60 draws for a script debug shape. Each pair of points is one line. The
 * points are relative to the shape location, which is also the rotation pivot, and already rotated.
 */
public final class PrimitiveShapeGeometry {

    private static final float TWO_PI = (float) (Math.PI * 2D);
    private static final float[] SINE = new float[65536];

    static {
        for (int i = 0; i < SINE.length; i++) {
            SINE[i] = (float) Math.sin(i * Math.PI * 2D / 65536D);
        }
    }

    private PrimitiveShapeGeometry() {
    }

    /**
     * Builds the native line list.
     *
     * @return x, y, z triples, two points per line, or an empty array for text and shapes without data
     */
    public static float[] lines(final PrimitiveShape shape) {
        if (shape.type() == null || shape.data() == null) {
            return new float[0];
        }
        final float scale = shape.scale() == null ? 1F : shape.scale();
        final Position3f location = shape.location() == null ? new Position3f(0F, 0F, 0F) : shape.location();
        final Lines lines = new Lines();
        if (shape.data() instanceof PrimitiveShape.Line line) {
            lines.add(0F, 0F, 0F, line.end().x() - location.x(), line.end().y() - location.y(), line.end().z() - location.z());
        } else if (shape.data() instanceof PrimitiveShape.Box box) {
            box(lines, box.bound().x() * scale / 2F, box.bound().y() * scale / 2F, box.bound().z() * scale / 2F);
        } else if (shape.data() instanceof PrimitiveShape.Segments segments) {
            final int count = Math.max(segments.segments(), 1);
            circle(lines, 0F, 0F, 0F, scale, 0F, 1F, 0F, count);
            if (shape.type() == ScriptModuleMinecraft_ScriptPrimitiveShapeType.Sphere) {
                circle(lines, 0F, 0F, 0F, scale, 0F, 0F, 1F, count);
                circle(lines, 0F, 0F, 0F, scale, 1F, 0F, 0F, count);
            }
        } else if (shape.data() instanceof PrimitiveShape.Arrow arrow) {
            arrow(lines, arrow, location);
        } else if (shape.data() instanceof PrimitiveShape.Cylinder cylinder) {
            cylinder(lines, cylinder.radiusX() * scale, cylinder.radiusZ() * scale, cylinder.height() * scale, cylinder.segments());
        } else if (shape.data() instanceof PrimitiveShape.Pyramid pyramid) {
            final float width = pyramid.width() * scale;
            // Native scales the width and height when it creates the shape, but not the depth.
            pyramid(lines, width, pyramid.depth() == null ? width : pyramid.depth(), pyramid.height() * scale);
        } else if (shape.data() instanceof PrimitiveShape.Ellipsoid ellipsoid) {
            ellipsoid(lines, ellipsoid.radii().x() * scale, ellipsoid.radii().y() * scale, ellipsoid.radii().z() * scale, ellipsoid.segments());
        } else if (shape.data() instanceof PrimitiveShape.Cone cone) {
            cone(lines, cone.radiusX() * scale, cone.radiusZ() * scale, cone.height() * scale, cone.segments());
        }
        final float[] points = lines.toArray();
        if (shape.rotation() != null) {
            rotate(points, shape.rotation());
        }
        return points;
    }

    private static void box(final Lines lines, final float x, final float y, final float z) {
        for (int i = 0; i < 4; i++) {
            final float a = (i & 1) == 0 ? -x : x;
            final float b = (i & 2) == 0 ? -y : y;
            lines.add(a, b, -z, a, b, z);
            final float c = (i & 1) == 0 ? -y : y;
            final float d = (i & 2) == 0 ? -z : z;
            lines.add(-x, c, d, x, c, d);
            final float e = (i & 1) == 0 ? -x : x;
            final float f = (i & 2) == 0 ? -z : z;
            lines.add(e, -y, f, e, y, f);
        }
    }

    /**
     * Native circle at 0x146c15ae0: the first basis vector is the normal crossed with the axis of its smallest
     * component, without normalizing it, and the angles come from the 65536 entry sine table.
     */
    private static void circle(final Lines lines, final float cx, final float cy, final float cz, final float radius,
                               final float nx, final float ny, final float nz, final int segments) {
        final float ax = Math.abs(nx);
        final float ay = Math.abs(ny);
        final float az = Math.abs(nz);
        final float ex = ax < ay && ax < az ? 1F : 0F;
        final float ey = ay <= ax && ay < az ? 1F : 0F;
        final float ez = az <= ax && az <= ay ? 1F : 0F;
        final float ux = ny * ez - nz * ey;
        final float uy = nz * ex - nx * ez;
        final float uz = nx * ey - ny * ex;
        final float vx = uy * nz - uz * ny;
        final float vy = uz * nx - ux * nz;
        final float vz = ux * ny - uy * nx;
        final float step = TWO_PI / segments;
        float px = 0F;
        float py = 0F;
        float pz = 0F;
        for (int i = 0; i <= segments; i++) {
            final float angle = i * step;
            final float cos = cosine(angle) * radius;
            final float sin = sine(angle) * radius;
            final float x = cx + ux * cos + vx * sin;
            final float y = cy + uy * cos + vy * sin;
            final float z = cz + uz * cos + vz * sin;
            if (i > 0) {
                lines.add(px, py, pz, x, y, z);
            }
            px = x;
            py = y;
            pz = z;
        }
    }

    /** Native arrows ignore the shape scale and clamp the head segments to 3 through 128. */
    private static void arrow(final Lines lines, final PrimitiveShape.Arrow arrow, final Position3f location) {
        final Position3f end = arrow.end() == null ? location : arrow.end();
        final float tx = end.x() - location.x();
        final float ty = end.y() - location.y();
        final float tz = end.z() - location.z();
        final float length = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (length > 0F) {
            final float nx = tx / length;
            final float ny = ty / length;
            final float nz = tz / length;
            final float headLength = arrow.headLength() == null ? 1F : arrow.headLength();
            final float headRadius = arrow.headRadius() == null ? .5F : arrow.headRadius();
            final int segments = Math.min(Math.max(arrow.headSegments() == null ? 4 : arrow.headSegments(), 3), 128);
            final float bx = tx - nx * headLength;
            final float by = ty - ny * headLength;
            final float bz = tz - nz * headLength;
            final int base = lines.size();
            circle(lines, bx, by, bz, headRadius, nx, ny, nz, segments);
            for (int i = 0; i < segments; i++) {
                final float[] point = lines.start(base + i);
                lines.add(point[0], point[1], point[2], tx, ty, tz);
                lines.add(point[0], point[1], point[2], bx, by, bz);
            }
        }
        lines.add(0F, 0F, 0F, tx, ty, tz);
    }

    /** Native cylinders draw both rings and a side line at every fourth segment. */
    private static void cylinder(final Lines lines, final float radiusX, final float radiusZ, final float height, final int segments) {
        final float half = height / 2F;
        for (int i = 0; i < segments; i++) {
            final float a = (float) i / segments * TWO_PI;
            final float b = (float) (i + 1) / segments * TWO_PI;
            final float x0 = (float) Math.cos(a) * radiusX;
            final float z0 = (float) Math.sin(a) * radiusZ;
            final float x1 = (float) Math.cos(b) * radiusX;
            final float z1 = (float) Math.sin(b) * radiusZ;
            lines.add(x0, half, z0, x1, half, z1);
            lines.add(x0, -half, z0, x1, -half, z1);
        }
        for (int i = 0; i < segments; i += 4) {
            final float a = (float) i / segments * TWO_PI;
            final float x = (float) Math.cos(a) * radiusX;
            final float z = (float) Math.sin(a) * radiusZ;
            lines.add(x, half, z, x, -half, z);
        }
    }

    private static void pyramid(final Lines lines, final float width, final float depth, final float height) {
        final float x = width / 2F;
        final float z = depth / 2F;
        final float y = -height / 2F;
        final float[][] corners = {{-x, -z}, {x, -z}, {x, z}, {-x, z}};
        for (int i = 0; i < 4; i++) {
            final float[] from = corners[i];
            final float[] to = corners[(i + 1) % 4];
            lines.add(from[0], y, from[1], to[0], y, to[1]);
        }
        for (float[] corner : corners) {
            lines.add(0F, -y, 0F, corner[0], y, corner[1]);
        }
    }

    /**
     * Native ellipsoids walk segments latitude bands and twice as many longitude steps. They draw a latitude line on
     * every fourth band and a longitude line on every fourth step.
     */
    private static void ellipsoid(final Lines lines, final float radiusX, final float radiusY, final float radiusZ, final int segments) {
        final int longitudes = segments * 2;
        for (int i = 0; i < segments; i++) {
            final float theta0 = (float) i / segments * (float) Math.PI;
            final float theta1 = (float) (i + 1) / segments * (float) Math.PI;
            for (int j = 0; j < longitudes; j++) {
                final float phi0 = (float) j / longitudes * (float) Math.PI * 2F;
                final float phi1 = (float) (j + 1) / longitudes * (float) Math.PI * 2F;
                if ((i & 3) == 0) {
                    lines.add(ellipsoidPoint(theta0, phi0, radiusX, radiusY, radiusZ), ellipsoidPoint(theta0, phi1, radiusX, radiusY, radiusZ));
                }
                if ((j & 3) == 0) {
                    lines.add(ellipsoidPoint(theta0, phi0, radiusX, radiusY, radiusZ), ellipsoidPoint(theta1, phi0, radiusX, radiusY, radiusZ));
                }
            }
        }
    }

    private static float[] ellipsoidPoint(final float theta, final float phi, final float radiusX, final float radiusY, final float radiusZ) {
        final float sin = (float) Math.sin(theta);
        return new float[]{radiusX * sin * (float) Math.cos(phi), radiusY * (float) Math.cos(theta), radiusZ * sin * (float) Math.sin(phi)};
    }

    private static void cone(final Lines lines, final float radiusX, final float radiusZ, final float height, final int segments) {
        final float half = height / 2F;
        for (int i = 0; i < segments; i++) {
            final float a = (float) i / segments * TWO_PI;
            final float b = (float) (i + 1) / segments * TWO_PI;
            final float x0 = (float) Math.cos(a) * radiusX;
            final float z0 = (float) Math.sin(a) * radiusZ;
            lines.add(0F, half, 0F, x0, -half, z0);
            lines.add(x0, -half, z0, (float) Math.cos(b) * radiusX, -half, (float) Math.sin(b) * radiusZ);
        }
    }

    /** Native rotation at 0x141a75290: degrees, right-handed, applied around Z, then Y, then X. */
    private static void rotate(final float[] points, final Position3f degrees) {
        final double x = Math.toRadians(degrees.x());
        final double y = Math.toRadians(degrees.y());
        final double z = Math.toRadians(degrees.z());
        final double cx = Math.cos(x);
        final double sx = Math.sin(x);
        final double cy = Math.cos(y);
        final double sy = Math.sin(y);
        final double cz = Math.cos(z);
        final double sz = Math.sin(z);
        for (int i = 0; i < points.length; i += 3) {
            // Z
            final double zx = points[i] * cz - points[i + 1] * sz;
            final double zy = points[i] * sz + points[i + 1] * cz;
            final double zz = points[i + 2];
            // Y
            final double yx = zx * cy + zz * sy;
            final double yz = -zx * sy + zz * cy;
            // X
            final double xy = zy * cx - yz * sx;
            final double xz = zy * sx + yz * cx;
            points[i] = (float) yx;
            points[i + 1] = (float) xy;
            points[i + 2] = (float) xz;
        }
    }

    private static float sine(final float radians) {
        return SINE[(int) (radians * 10430.378F) & 65535];
    }

    private static float cosine(final float radians) {
        return SINE[(int) (radians * 10430.378F + 16384F) & 65535];
    }

    private static final class Lines {

        private float[] points = new float[48];
        private int size;

        private void add(final float x0, final float y0, final float z0, final float x1, final float y1, final float z1) {
            if (this.size + 6 > this.points.length) {
                this.points = Arrays.copyOf(this.points, this.points.length * 2);
            }
            this.points[this.size++] = x0;
            this.points[this.size++] = y0;
            this.points[this.size++] = z0;
            this.points[this.size++] = x1;
            this.points[this.size++] = y1;
            this.points[this.size++] = z1;
        }

        private void add(final float[] from, final float[] to) {
            this.add(from[0], from[1], from[2], to[0], to[1], to[2]);
        }

        /**
         * Counts the lines so far.
         *
         * @return the line count
         */
        private int size() {
            return this.size / 6;
        }

        /**
         * Reads the start of a line.
         *
         * @return the start point
         */
        private float[] start(final int line) {
            return new float[]{this.points[line * 6], this.points[line * 6 + 1], this.points[line * 6 + 2]};
        }

        private float[] toArray() {
            return Arrays.copyOf(this.points, this.size);
        }

    }

}
