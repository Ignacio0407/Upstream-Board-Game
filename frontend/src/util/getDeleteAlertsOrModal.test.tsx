import { describe, it, expect, vi } from 'vitest';
import getDeleteAlertsOrModal from './getDeleteAlertsOrModal';
import React from 'react';

describe('getDeleteAlertsOrModal', () => {
    
    it('adds a dismissible alert even if json has statusCode', () => {
        const setAlerts = vi.fn();
        const json = { statusCode: 400, message: 'Conflict' };
        const initialAlerts: any[] = [];

        getDeleteAlertsOrModal(json, 1, initialAlerts, setAlerts);

        const newAlertsArray = setAlerts.mock.calls[0][0];
        expect(newAlertsArray).toHaveLength(1);
        expect(newAlertsArray[0].id).toBe('alert-1');
        expect(newAlertsArray[0].alert.props.children).toBe('Conflict');
    });

    it('adds an alert if json has no statusCode and allows dismissing it', () => {
        const setAlerts = vi.fn();
        const json = { statusCode: null, message: 'Deleted successfully' };
        
        const initialAlerts = [{ id: 'alert-old', alert: React.createElement('div') }];
        
        getDeleteAlertsOrModal(json as any, 1, initialAlerts, setAlerts);
        
        expect(setAlerts).toHaveBeenCalledTimes(1);

        const newAlertsArray = setAlerts.mock.calls[0][0];
        
        expect(newAlertsArray).toHaveLength(2);
        expect(newAlertsArray[1].id).toBe('alert-1');

        const alertElement = newAlertsArray[1].alert;
        expect(alertElement.props.toggle).toBeDefined();

        alertElement.props.toggle();

        expect(setAlerts).toHaveBeenCalledTimes(2);
        
        const dismissedAlertsArray = setAlerts.mock.calls[1][0];
        expect(dismissedAlertsArray).toHaveLength(1);
        expect(dismissedAlertsArray[0].id).toBe('alert-old');
    });
});