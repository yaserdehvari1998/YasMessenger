
mod wallet_crypto;

use base64::{engine::general_purpose::STANDARD, Engine as _};

uniffi::setup_scaffolding!();

#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum YasWalletError {
    #[error("Invalid wallet data")]
    InvalidData,

    #[error("Unsupported network")]
    UnsupportedNetwork,

    #[error("{message}")]
    Wallet { message: String },
}

pub type Result<T> = std::result::Result<T, YasWalletError>;

#[derive(Debug, Clone, Copy, uniffi::Enum)]
pub enum YasWalletNetwork {
    TronTrc20,
    EthereumErc20,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct YasWalletAccount {
    pub address: String,
    pub network: YasWalletNetwork,
    pub currency: String,
}

/// Derives a wallet account for the selected network.
#[uniffi::export]
pub fn yas_wallet_account(
    recovery_phrase: String,
    network: YasWalletNetwork,
) -> Result<YasWalletAccount> {
    wallet_crypto::derive_account(&recovery_phrase, network)
}

/// Validates a wallet address, including the TRON checksum.
#[uniffi::export]
pub fn is_valid_wallet_address(
    address: String,
    network: YasWalletNetwork,
) -> bool {
    wallet_crypto::validate_address(&address, network)
}

/// Validates an English BIP39 recovery phrase.
#[uniffi::export]
pub fn yas_validate_recovery_phrase(
    recovery_phrase: String,
) -> bool {
    bip39::Mnemonic::parse_in(
        bip39::Language::English,
        recovery_phrase,
    ).is_ok()
}

/// Returns the supported stablecoin symbol.
#[uniffi::export]
pub fn wallet_currency() -> String {
    "USDT".to_owned()
}

/// Returns the supported networks.
#[uniffi::export]
pub fn supported_wallet_networks() -> Vec<YasWalletNetwork> {
    vec![
        YasWalletNetwork::TronTrc20,
        YasWalletNetwork::EthereumErc20,
    ]
}

/// Encodes transaction data using Base64.
#[uniffi::export]
pub fn encode_transaction_data(data: Vec<u8>) -> String {
    STANDARD.encode(data)
}

/// Decodes Base64 transaction data.
#[uniffi::export]
pub fn decode_transaction_data(data: String) -> Result<Vec<u8>> {
    STANDARD
        .decode(data)
        .map_err(|_| YasWalletError::InvalidData)
}

#[cfg(test)]
mod tests {
    use super::*;

    const TEST_PHRASE: &str =
        "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about";

    #[test]
    fn supports_both_networks() {
        let networks = supported_wallet_networks();

        assert_eq!(networks.len(), 2);
        assert!(matches!(
            networks[0],
            YasWalletNetwork::TronTrc20
        ));
        assert!(matches!(
            networks[1],
            YasWalletNetwork::EthereumErc20
        ));
    }

    #[test]
    fn derives_ethereum_account() {
        let account = yas_wallet_account(
            TEST_PHRASE.to_owned(),
            YasWalletNetwork::EthereumErc20,
        ).unwrap();

        assert!(account.address.starts_with("0x"));
        assert_eq!(account.address.len(), 42);
        assert_eq!(account.currency, "USDT");
    }

    #[test]
    fn derives_tron_account() {
        let account = yas_wallet_account(
            TEST_PHRASE.to_owned(),
            YasWalletNetwork::TronTrc20,
        ).unwrap();

        assert!(account.address.starts_with('T'));
        assert_eq!(account.address.len(), 34);
        assert_eq!(account.currency, "USDT");
    }

    #[test]
    fn validates_ethereum_address() {
        let address =
            "0x1111111111111111111111111111111111111111";

        assert!(is_valid_wallet_address(
            address.to_owned(),
            YasWalletNetwork::EthereumErc20,
        ));
    }

    #[test]
    fn rejects_invalid_addresses() {
        assert!(!is_valid_wallet_address(
            "invalid".to_owned(),
            YasWalletNetwork::TronTrc20,
        ));

        assert!(!is_valid_wallet_address(
            "invalid".to_owned(),
            YasWalletNetwork::EthereumErc20,
        ));
    }

    #[test]
    fn encodes_and_decodes_transaction_data() {
        let original = vec![1, 2, 3, 4];

        let encoded = encode_transaction_data(original.clone());
        let decoded = decode_transaction_data(encoded).unwrap();

        assert_eq!(original, decoded);
    }

    #[test]
    fn rejects_invalid_recovery_phrase() {
        assert!(!yas_validate_recovery_phrase(
            "not a valid recovery phrase".to_owned()
        ));
    }
}