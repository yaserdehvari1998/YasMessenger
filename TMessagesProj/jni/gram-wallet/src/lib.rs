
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

type Result<T> = std::result::Result<T, YasWalletError>;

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

#[derive(Debug, Clone, uniffi::Record)]
pub struct YasWalletBalance {
    pub amount: String,
    pub currency: String,
    pub network: YasWalletNetwork,
}

fn validate_address(address: &str, network: YasWalletNetwork) -> bool {
    match network {
        YasWalletNetwork::TronTrc20 => {
            address.starts_with('T')
                && address.len() == 34
                && bs58::decode(address).into_vec().is_ok()
        }
        YasWalletNetwork::EthereumErc20 => {
            address.starts_with("0x")
                && address.len() == 42
                && address[2..].chars().all(|c| c.is_ascii_hexdigit())
        }
    }
}

/// Validates a wallet address for the selected network.
#[uniffi::export]
pub fn is_valid_wallet_address(
    address: String,
    network: YasWalletNetwork,
) -> bool {
    validate_address(&address, network)
}

/// Encodes transaction data using standard Base64.
#[uniffi::export]
pub fn encode_transaction_data(data: Vec<u8>) -> String {
    STANDARD.encode(data)
}

/// Decodes transaction data.
#[uniffi::export]
pub fn decode_transaction_data(data: String) -> Result<Vec<u8>> {
    STANDARD
        .decode(data)
        .map_err(|_| YasWalletError::InvalidData)
}

/// Returns the supported stablecoin symbol.
#[uniffi::export]
pub fn wallet_currency() -> String {
    "USDT".to_owned()
}

/// Returns the supported wallet networks.
#[uniffi::export]
pub fn supported_wallet_networks() -> Vec<YasWalletNetwork> {
    vec![
        YasWalletNetwork::TronTrc20,
        YasWalletNetwork::EthereumErc20,
    ]
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn supports_both_networks() {
        let networks = supported_wallet_networks();

        assert_eq!(networks.len(), 2);
        assert!(matches!(networks[0], YasWalletNetwork::TronTrc20));
        assert!(matches!(networks[1], YasWalletNetwork::EthereumErc20));
    }

    #[test]
    fn validates_ethereum_address_format() {
        let address =
            "0x1111111111111111111111111111111111111111".to_owned();

        assert!(is_valid_wallet_address(
            address,
            YasWalletNetwork::EthereumErc20
        ));
    }

    #[test]
    fn rejects_invalid_addresses() {
        assert!(!is_valid_wallet_address(
            "invalid".to_owned(),
            YasWalletNetwork::TronTrc20
        ));

        assert!(!is_valid_wallet_address(
            "invalid".to_owned(),
            YasWalletNetwork::EthereumErc20
        ));
    }

    #[test]
    fn encodes_and_decodes_transaction_data() {
        let original = vec![1, 2, 3, 4];

        let encoded = encode_transaction_data(original.clone());
        let decoded = decode_transaction_data(encoded).unwrap();

        assert_eq!(original, decoded);
    }
}
