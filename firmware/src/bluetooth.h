#pragma once

#include <Arduino.h>
#include <NimBLEDevice.h>
#include <protocol.h>
#include <settings.h>

// Ce que la carte fait des messages reçus. Appelé depuis la tâche Bluetooth.
class BluetoothHandler {
 public:
  virtual ~BluetoothHandler() = default;
  virtual void onNumberedText(const uint8_t* data, size_t length) = 0;
  virtual void onPlainText(const uint8_t* data, size_t length) = 0;
  virtual void onCommand(uint8_t command) = 0;
  virtual void onPointer(const uint8_t* data, size_t length) = 0;
  virtual void onDisconnected() = 0;
  virtual void onSettings(const dixit::Settings& settings) = 0;
  virtual dixit::Settings currentSettings() = 0;
  virtual dixit::Status currentStatus() = 0;
};

// Liaison avec le téléphone. Seuls les appareils autorisés peuvent lire ou écrire.
class Bluetooth : private NimBLEServerCallbacks, private NimBLECharacteristicCallbacks {
 public:
  void begin(BluetoothHandler& handler);

  // À appeler souvent : ferme l'appairage et écarte les appareils non autorisés.
  void update();

  void openPairing();
  bool isPairingOpen() const;
  bool isConnected() const { return authorized_; }
  // Vrai si tous les appareils autorisés sont effacés.
  bool forgetAll();
  void notifyStatus(const dixit::Status& status);

 private:
  static constexpr uint16_t NO_CONNECTION = 0xFFFF;

  void onConnect(NimBLEServer* server, NimBLEConnInfo& info) override;
  void onDisconnect(NimBLEServer* server, NimBLEConnInfo& info, int reason) override;
  void onAuthenticationComplete(NimBLEConnInfo& info) override;
  void onRead(NimBLECharacteristic* characteristic, NimBLEConnInfo& info) override;
  void onWrite(NimBLECharacteristic* characteristic, NimBLEConnInfo& info) override;

  BluetoothHandler* handler_ = nullptr;
  NimBLEServer* server_ = nullptr;
  NimBLECharacteristic* numbered_ = nullptr;
  NimBLECharacteristic* plain_ = nullptr;
  NimBLECharacteristic* settings_ = nullptr;
  NimBLECharacteristic* command_ = nullptr;
  NimBLECharacteristic* status_ = nullptr;
  NimBLECharacteristic* pointer_ = nullptr;
  volatile bool authorized_ = false;
  volatile uint16_t connection_ = NO_CONNECTION;
  volatile uint32_t connectedAt_ = 0;
};
