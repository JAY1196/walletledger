package com.walletledger.service;

import com.walletledger.entity.User;
import com.walletledger.entity.Wallet;
import com.walletledger.entity.WalletType;
import com.walletledger.repository.UserRepository;
import com.walletledger.repository.WalletRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SystemBankSeedValidatorTest {

    private static final UUID SYSTEM_USER_ID =
            UUID.fromString("00000000-0000-0000-0000-000000000001");

    private static final UUID SYSTEM_WALLET_ID =
            UUID.fromString("00000000-0000-0000-0000-000000000002");

    private static final String SYSTEM_USER_NAME = "WalletLedger System Bank";
    private static final String SYSTEM_USER_EMAIL =
            "system-bank@walletledger.internal";

    private UserRepository userRepository;
    private WalletRepository walletRepository;
    private SystemBankSeedValidator validator;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        walletRepository = mock(WalletRepository.class);

        validator = new SystemBankSeedValidator(
                userRepository,
                walletRepository
        );
    }

    @Test
    void rejectsMissingSystemBankUser() {
        when(userRepository.findById(SYSTEM_USER_ID))
                .thenReturn(Optional.empty());

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> validator.run(null)
        );

        assertEquals(
                "Required system-bank user is missing.",
                exception.getMessage()
        );

        verify(walletRepository, never()).findById(SYSTEM_WALLET_ID);
    }

    @Test
    void rejectsIncorrectSystemBankUserName() {
        when(userRepository.findById(SYSTEM_USER_ID))
                .thenReturn(Optional.of(new User(
                        SYSTEM_USER_ID,
                        "Incorrect System Bank",
                        SYSTEM_USER_EMAIL
                )));

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> validator.run(null)
        );

        assertEquals(
                "System-bank user identity does not match the expected seed.",
                exception.getMessage()
        );

        verify(walletRepository, never()).findById(SYSTEM_WALLET_ID);
    }

    @Test
    void rejectsIncorrectSystemBankUserEmail() {
        when(userRepository.findById(SYSTEM_USER_ID))
                .thenReturn(Optional.of(new User(
                        SYSTEM_USER_ID,
                        SYSTEM_USER_NAME,
                        "incorrect@walletledger.internal"
                )));

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> validator.run(null)
        );

        assertEquals(
                "System-bank user identity does not match the expected seed.",
                exception.getMessage()
        );

        verify(walletRepository, never()).findById(SYSTEM_WALLET_ID);
    }

    @Test
    void rejectsMissingSystemBankWallet() {
        givenValidSystemUser();

        when(walletRepository.findById(SYSTEM_WALLET_ID))
                .thenReturn(Optional.empty());

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> validator.run(null)
        );

        assertEquals(
                "Required system-bank wallet is missing.",
                exception.getMessage()
        );
    }

    @Test
    void rejectsSystemWalletWithIncorrectOwner() {
        givenValidSystemUser();
        givenSystemWallet(
                UUID.randomUUID(),
                WalletType.SYSTEM,
                "INR"
        );

        assertInvalidWallet();
    }

    @Test
    void rejectsSystemWalletWithIncorrectType() {
        givenValidSystemUser();
        givenSystemWallet(
                SYSTEM_USER_ID,
                WalletType.USER,
                "INR"
        );

        assertInvalidWallet();
    }

    @Test
    void rejectsSystemWalletWithIncorrectCurrency() {
        givenValidSystemUser();
        givenSystemWallet(
                SYSTEM_USER_ID,
                WalletType.SYSTEM,
                "USD"
        );

        assertInvalidWallet();
    }

    @Test
    void acceptsValidSystemBankSeed() {
        givenValidSystemUser();
        givenSystemWallet(
                SYSTEM_USER_ID,
                WalletType.SYSTEM,
                "INR"
        );

        assertDoesNotThrow(() -> validator.run(null));
    }

    private void givenValidSystemUser() {
        when(userRepository.findById(SYSTEM_USER_ID))
                .thenReturn(Optional.of(new User(
                        SYSTEM_USER_ID,
                        SYSTEM_USER_NAME,
                        SYSTEM_USER_EMAIL
                )));
    }

    private void givenSystemWallet(
            UUID ownerId,
            WalletType walletType,
            String currency
    ) {
        Wallet wallet = mock(Wallet.class);

        when(wallet.getUserId()).thenReturn(ownerId);
        when(wallet.getWalletType()).thenReturn(walletType);
        when(wallet.getCurrency()).thenReturn(currency);

        when(walletRepository.findById(SYSTEM_WALLET_ID))
                .thenReturn(Optional.of(wallet));
    }

    private void assertInvalidWallet() {
        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> validator.run(null)
        );

        assertEquals(
                "System-bank wallet ownership, type, or currency is invalid.",
                exception.getMessage()
        );
    }
}
