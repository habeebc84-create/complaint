package edu.campus.complaints;

import edu.campus.complaints.domain.Role;
import edu.campus.complaints.domain.Status;
import edu.campus.complaints.security.LoginThrottle;
import edu.campus.complaints.service.ComplaintCodeService;
import edu.campus.complaints.service.CsvWriter;
import edu.campus.complaints.service.FileValidator;
import edu.campus.complaints.service.PasswordPolicy;
import edu.campus.complaints.web.error.ApiException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.*;

class UnitTests {

    @Test void complaintCodeFormat() {
        assertThat(ComplaintCodeService.format(2026, 1)).isEqualTo("CMP-2026-00001");
        assertThat(ComplaintCodeService.format(2026, 12345)).isEqualTo("CMP-2026-12345");
        assertThat(ComplaintCodeService.format(2027, 123456)).isEqualTo("CMP-2027-123456");
    }

    @Test void statusTransitions() {
        assertThat(Status.PENDING.canMoveTo(Status.IN_PROGRESS, Role.DEPARTMENT)).isTrue();
        assertThat(Status.IN_PROGRESS.canMoveTo(Status.RESOLVED, Role.DEPARTMENT)).isTrue();
        assertThat(Status.RESOLVED.canMoveTo(Status.IN_PROGRESS, Role.DEPARTMENT)).isFalse();
        assertThat(Status.RESOLVED.canMoveTo(Status.IN_PROGRESS, Role.ADMIN)).isTrue();
        assertThat(Status.PENDING.canMoveTo(Status.PENDING, Role.ADMIN)).isFalse();
    }

    @Test void fileValidatorChecksMagicBytesAndExtension() {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2};
        byte[] pdf = "%PDF-1.7 test".getBytes();
        assertThat(FileValidator.detect(png, "photo.png")).isEqualTo("image/png");
        assertThat(FileValidator.detect(pdf, "doc.PDF")).isEqualTo("application/pdf");
        assertThatThrownBy(() -> FileValidator.detect(png, "photo.pdf")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> FileValidator.detect("<script>".getBytes(), "x.png")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> FileValidator.detect("MZ...".getBytes(), "virus.exe")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> FileValidator.detect(new byte[0], "a.png")).isInstanceOf(ApiException.class);
        assertThat(FileValidator.safeName("../../etc/pass wd<>.png")).doesNotContain("/").doesNotContain("<");
    }

    @Test void csvNeutralisesFormulas() {
        assertThat(CsvWriter.cell("=HYPERLINK(\"x\")")).startsWith("\"'=");
        assertThat(CsvWriter.cell("+1")).isEqualTo("\"'+1\"");
        assertThat(CsvWriter.cell("a,b")).isEqualTo("\"a,b\"");
        assertThat(CsvWriter.row(List.of("x", 1))).isEqualTo("x,1\r\n");
    }

    @Test void passwordPolicy() {
        assertThatThrownBy(() -> PasswordPolicy.check("short1")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> PasswordPolicy.check("onlyletterslong")).isInstanceOf(ApiException.class);
        assertThatCode(() -> PasswordPolicy.check("GoodPassword1")).doesNotThrowAnyException();
    }

    @Test void loginThrottleBlocksAfterFiveFailures() {
        LoginThrottle t = new LoginThrottle();
        for (int i = 0; i < 5; i++) t.recordFailure("user@x", "1.1.1.1");
        assertThat(t.isBlocked("user@x", "1.1.1.1")).isTrue();
        assertThat(t.isBlocked("other@x", "2.2.2.2")).isFalse();
        assertThat(t.tryAcquire("k", 2)).isTrue();
        assertThat(t.tryAcquire("k", 2)).isTrue();
        assertThat(t.tryAcquire("k", 2)).isFalse();
    }
}
