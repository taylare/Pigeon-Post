package com.pigeonpost.delivery;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PayloadSignerTest
{
    private static final String SECRET = "whsec_test";
    private static final long TIMESTAMP = 1_700_000_000L;
    private static final String BODY = "{\"a\":1}";

    /** Expected value produced independently with: printf '1700000000.{"a":1}' | openssl dgst -sha256 -hmac whsec_test */
    private static final String EXPECTED_HEX = "38877139021993b830af32feea6e18a8da83eb2f6e49ee50bd9e4cf4ca4d3789";

    private final PayloadSigner signer = new PayloadSigner();

    @Test
    void signMatchesAnIndependentlyComputedHmac()
    {
        String header = signer.sign(SECRET, TIMESTAMP, BODY);

        assertThat(header).isEqualTo("t=" + TIMESTAMP + ",v1=" + EXPECTED_HEX);
    }

    @Test
    void verifyAcceptsAValidSignatureInsideTheTolerance()
    {
        String header = signer.sign(SECRET, TIMESTAMP, BODY);

        assertThat(signer.verify(SECRET, header, BODY, TIMESTAMP + 60, 300)).isTrue();
    }

    @Test
    void verifyRejectsATamperedBody()
    {
        String header = signer.sign(SECRET, TIMESTAMP, BODY);

        assertThat(signer.verify(SECRET, header, "{\"a\":2}", TIMESTAMP, 300)).isFalse();
    }

    @Test
    void verifyRejectsTheWrongSecret()
    {
        String header = signer.sign(SECRET, TIMESTAMP, BODY);

        assertThat(signer.verify("whsec_other", header, BODY, TIMESTAMP, 300)).isFalse();
    }

    @Test
    void verifyRejectsAReplayedOldRequest()
    {
        String header = signer.sign(SECRET, TIMESTAMP, BODY);

        // Ten minutes later with a five minute tolerance
        assertThat(signer.verify(SECRET, header, BODY, TIMESTAMP + 600, 300)).isFalse();
    }

    @Test
    void verifyRejectsMalformedHeaders()
    {
        assertThat(signer.verify(SECRET, "garbage", BODY, TIMESTAMP, 300)).isFalse();
        assertThat(signer.verify(SECRET, "t=abc,v1=00", BODY, TIMESTAMP, 300)).isFalse();
        assertThat(signer.verify(SECRET, "v1=00", BODY, TIMESTAMP, 300)).isFalse();
    }
}
