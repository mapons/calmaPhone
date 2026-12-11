package org.calmaphone.app.core.contracts

/**
 * Composite contract that unifies security, integrated app preferences,
 * device settings, and sensor tolerances into a single cohesive facade.
 *
 * Implements segregated sub-contracts:
 * - [ISecurityManager]: PIN authentication, Kiosk lockdown, security policies
 * - [IIntegratedAppsSettings]: Sub-app activation and feature preferences
 * - [IDeviceSettings]: Display, layout, tones, volume, notifications
 * - [ISensorSettings]: Wake sensors calibrations and tolerances
 */
interface IPinSecurityManager :
    ISecurityManager,
    IIntegratedAppsSettings,
    IDeviceSettings,
    ISensorSettings
