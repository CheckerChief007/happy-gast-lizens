package at.felix.waidwerk.client;

public interface CorpseState {
    /** Breite der haengenden Beute, 0 = haengt nicht. */
    float waidwerk$hang();
    void waidwerk$setHang(float width);

    float waidwerk$lift();
    void waidwerk$setLift(float lift);

    float waidwerk$shift();
    void waidwerk$setShift(float shift);
}
