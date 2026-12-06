package playground.sim;

/** A grid coordinate. */
public record Pt(int x, int y) {
    public String key() {
        return x + "," + y;
    }

    public Pt plus(int dx, int dy) {
        return new Pt(x + dx, y + dy);
    }
}
