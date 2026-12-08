package org.misqzy.townycontrolmap.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.operation.union.UnaryUnionOp;
import org.misqzy.townycontrolmap.core.Footprint.Point;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Cell;

final class PlotGeometry {
    private static final GeometryFactory FACTORY = new GeometryFactory();
    private static final Comparator<Cell> ROW_ORDER = Comparator.comparingInt(Cell::z).thenComparingInt(Cell::x);

    private PlotGeometry() {}

    static List<Footprint> merge(Set<Cell> cells, int cellSize) {
        if (cells.isEmpty()) {
            return List.of();
        }
        if (cells.size() == 1) {
            Cell only = cells.iterator().next();
            return List.of(rectangle(only, only, cellSize));
        }

        var sorted = cells.stream().sorted(ROW_ORDER).toList();
        var strips = new ArrayList<Geometry>();
        Cell start = sorted.getFirst();
        Cell end = start;
        for (Cell cell : sorted.subList(1, sorted.size())) {
            if (cell.z() != end.z() || cell.x() != (long) end.x() + 1) {
                strips.add(strip(start, end, cellSize));
                start = cell;
            }
            end = cell;
        }
        if (strips.isEmpty()) {
            return List.of(rectangle(start, end, cellSize));
        }
        strips.add(strip(start, end, cellSize));

        Geometry union = UnaryUnionOp.union(strips);
        union.normalize();
        return IntStream.range(0, union.getNumGeometries())
                .mapToObj(index -> footprint((Polygon) union.getGeometryN(index)))
                .toList();
    }

    private static Footprint rectangle(Cell start, Cell end, int size) {
        double x1 = (double) start.x() * size;
        double x2 = ((double) end.x() + 1) * size;
        double z1 = (double) start.z() * size;
        double z2 = z1 + size;
        return new Footprint(List.of(
                new Point(x1, z1),
                new Point(x1, z2),
                new Point(x2, z2),
                new Point(x2, z1)
        ), List.of());
    }

    private static Geometry strip(Cell start, Cell end, int size) {
        double x = (double) start.x() * size;
        double z = (double) start.z() * size;
        return FACTORY.toGeometry(new Envelope(x, ((double) end.x() + 1) * size, z, z + size));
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
