package dev.openchannel.radio;

public final class FrequencyInput {
    private final int wholeDigits;
    private final int modulus;
    private int hundredths;

    public FrequencyInput(int wholeDigits) {
        if (wholeDigits < 1 || wholeDigits > 4) throw new IllegalArgumentException("wholeDigits must be 1-4");
        this.wholeDigits = wholeDigits;
        this.modulus = (int) Math.pow(10, wholeDigits + 2);
    }

    public void typeDigit(int digit) {
        if (digit < 0 || digit > 9) throw new IllegalArgumentException("Not a digit: " + digit);
        hundredths = (hundredths * 10 + digit) % modulus;
    }

    public void backspace() {
        hundredths /= 10;
    }

    public void clear() {
        hundredths = 0;
    }

    public Frequency frequency() {
        return Frequency.ofHundredths(hundredths);
    }

    public String display() {
        return frequency().format(wholeDigits);
    }
}
