package org.misqzy.townycontrolmap.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import lombok.experimental.UtilityClass;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.operation.union.UnaryUnionOp;
import org.misqzy.townycontrolmap.core.Footprint.Point;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Cell;

@UtilityClass
final class PlotGeometry {
    private static final GeometryFactory FACTORY = new GeometryFactory();
    private static final Comparator<Cell> ROW_ORDER = Comparator.comparingInt(Cell::z).thenComparingInt(Cell::x);

    static List<Footprint> merge(Set<Cell> cells, int cellSize) {
        if (cells.isEmpty()) {
            return List.of();
        }
        if (cells.size() == 1) {
            Cell only = cells.iterator().next();
            return List.of(rectangle(only.x(), only.x(), only.z(), only.z(), cellSize));
        }

        Cell[] sorted = cells.toArray(Cell[]::new);
        Arrays.sort(sorted, ROW_ORDER);

        var strips = new ArrayList<Strip>();
        Map<Long, Strip> lastBySpan = new HashMap<>();
        Cell start = sorted[0];
        Cell end = start;
        for (int index = 1; index < sorted.length; index++) {
            Cell cell = sorted[index];
            if (cell.z() != end.z() || cell.x() != (long) end.x() + 1) {
                addStrip(strips, lastBySpan, start.x(), end.x(), end.z());
                start = cell;
            }
            end = cell;
        }
        addStrip(strips, lastBySpan, start.x(), end.x(), end.z());

        if (strips.size() == 1) {
            Strip only = strips.getFirst();
            return List.of(rectangle(only.x1, only.x2, only.z1, only.z2, cellSize));
        }

        var geometries = new ArrayList<Geometry>(strips.size());
        for (Strip strip : strips) {
            geometries.add(strip.toGeometry(cellSize));
        }
        Geometry union = UnaryUnionOp.union(geometries);
        union.normalize();
        return IntStream.range(0, union.getNumGeometries())
                .mapToObj(index -> footprint((Polygon) union.getGeometryN(index)))
                .toList();
    }

    private static void addStrip(List<Strip> strips, Map<Long, Strip> lastBySpan, int x1, int x2, int z) {
        long spanKey = ((long) x1 << 32) | (x2 & 0xffffffffL);
        Strip previous = lastBySpan.get(spanKey);
        if (previous != null && previous.z2 == (long) z - 1) {
            previous.z2 = z;
            return;
        }
        Strip strip = new Strip(x1, x2, z, z);
        strips.add(strip);
        lastBySpan.put(spanKey, strip);
    }

    private static Footprint rectangle(int x1Cell, int x2Cell, int z1Cell, int z2Cell, int size) {
        double x1 = (double) x1Cell * size;
        double x2 = ((double) x2Cell + 1) * size;
        double z1 = (double) z1Cell * size;
        double z2 = ((double) z2Cell + 1) * size;
        return new Footprint(List.of(
                new Point(x1, z1),
                new Point(x1, z2),
                new Point(x2, z2),
                new Point(x2, z1)
        ), List.of());
    }

    private static final class Strip {
        private final int x1;
        private final int x2;
        private final int z1;
        private int z2;

        private Strip(int x1, int x2, int z1, int z2) {
            this.x1 = x1;
            this.x2 = x2;
            this.z1 = z1;
            this.z2 = z2;
        }

        private Geometry toGeometry(int size) {
            return FACTORY.toGeometry(new Envelope(
                    (double) x1 * size, ((double) x2 + 1) * size,
                    (double) z1 * size, ((double) z2 + 1) * size));
        }
    }

    private static Footprint footprint(Polygon polygon) {
        return new Footprint(
                points(polygon.getExteriorRing()),
                IntStream.range(0, polygon.getNumInteriorRing())
                        .mapToObj(polygon::getInteriorRingN)
                        .map(PlotGeometry::points)
                        .toList()
        );
    }

    private static List<Point> points(LinearRing ring) {
        var coordinates = ring.getCoordinates();
        int size = coordinates.length - 1;
        List<Point> points = new ArrayList<>();
        for (int index = 0; index < size; index++) {
            var before = coordinates[(index + size - 1) % size];
            var current = coordinates[index];
            var after = coordinates[index + 1];
            boolean straight = (before.x == current.x && current.x == after.x)
                    || (before.y == current.y && current.y == after.y);
            if (!straight) {
                points.add(new Point(current.x, current.y));
            }
        }
        return points;
    }
}
