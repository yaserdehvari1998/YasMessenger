
use std::str::FromStr;

use bip32::{DerivationPath, XPrv};
use bip39::{Language, Mnemonic};
use k256::ecdsa::SigningKey;
use sha2::{Digest, Sha256};
use sha3::Keccak256;
use zeroize::Zeroizing;

use crate::{
    Result,
    YasWalletAccount,
    YasWalletError,
    YasWalletNetwork,
};

fn invalid(message: &str) -> YasWalletError {
    YasWalletError::Wallet {
        message: message.to_owned(),
    }
}

fn derive_private_key(
    phrase: &str,
    network: YasWalletNetwork,
) -> Result<Zeroizing<Vec<u8>>> {
    let mnemonic = Mnemonic::parse_in(
        Language::English,
        phrase,
    )
    .map_err(|_| invalid("Invalid recovery phrase"))?;

    let seed = Zeroizing::new(mnemonic.to_seed(""));

    let path_string = match network {
        YasWalletNetwork::TronTrc20 => "m/44'/195'/0'/0/0",
        YasWalletNetwork::EthereumErc20 => "m/44'/60'/0'/0/0",
    };

    let path = DerivationPath::from_str(path_string)
        .map_err(|_| invalid("Invalid derivation path"))?;

    let private_key = XPrv::derive_from_path(
        seed.as_ref(),
        &path,
    )
    .map_err(|_| invalid("Wallet key derivation failed"))?;

    Ok(Zeroizing::new(
        private_key.private_key().to_bytes().to_vec(),
    ))
}

fn ethereum_address(private_key: &[u8]) -> Result<String> {
    let signing_key = SigningKey::from_slice(private_key)
        .map_err(|_| invalid("Invalid private key"))?;

    let public_key = signing_key
        .verifying_key()
        .to_encoded_point(false);

    let hash = Keccak256::digest(
        &public_key.as_bytes()[1..],
    );

    Ok(format!("0x{}", hex::encode(&hash[12..])))
}

fn tron_address(private_key: &[u8]) -> Result<String> {
    let signing_key = SigningKey::from_slice(private_key)
        .map_err(|_| invalid("Invalid private key"))?;

    let public_key = signing_key
        .verifying_key()
        .to_encoded_point(false);

    let hash = Keccak256::digest(
        &public_key.as_bytes()[1..],
    );

    let mut payload = Vec::with_capacity(25);

    // TRON mainnet address prefix.
    payload.push(0x41);
    payload.extend_from_slice(&hash[12..]);

    let first = Sha256::digest(&payload);
    let second = Sha256::digest(first);

    payload.extend_from_slice(&second[..4]);

    Ok(bs58::encode(payload).into_string())
}

pub(crate) fn derive_account(
    phrase: &str,
    network: YasWalletNetwork,
) -> Result<YasWalletAccount> {
    let private_key = derive_private_key(phrase, network)?;

    let address = match network {
        YasWalletNetwork::TronTrc20 => {
            tron_address(&private_key)?
        }
        YasWalletNetwork::EthereumErc20 => {
            ethereum_address(&private_key)?
        }
    };

    Ok(YasWalletAccount {
        address,
        network,
        currency: "USDT".to_owned(),
    })
}

pub(crate) fn validate_address(
    address: &str,
    network: YasWalletNetwork,
) -> bool {
    match network {
        YasWalletNetwork::EthereumErc20 => {
            address.len() == 42
                && address.starts_with("0x")
                && address[2..]
                    .chars()
                    .all(|c| c.is_ascii_hexdigit())
        }

        YasWalletNetwork::TronTrc20 => {
            let decoded = match bs58::decode(address).into_vec() {
                Ok(value) => value,
                Err(_) => return false,
            };

            if decoded.len() != 25 || decoded[0] != 0x41 {
                return false;
            }

            let payload = &decoded[..21];
            let checksum = &decoded[21..];

            let first = Sha256::digest(payload);
            let second = Sha256::digest(first);

            checksum == &second[..4]
        }
    }
}
