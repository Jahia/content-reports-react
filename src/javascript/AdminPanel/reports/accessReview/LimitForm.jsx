import React, {useState} from 'react';
import PropTypes from 'prop-types';
import {useTranslation} from 'react-i18next';
import styles from './AccessReview.module.scss';

const DAYS_ID = 'content-reports-access-review-days';
const MAX_DAYS = 36500;

const isValid = days => /^\d+$/.test(days) && Number(days) >= 1 && Number(days) <= MAX_DAYS;

/** A number of days, and a box that keeps only the lines to review. */
const LimitForm = ({daysLabel, onlyLabel, filters, onApply}) => {
    const {t} = useTranslation('contentReportReact');
    const [days, setDays] = useState(String(filters.days));
    const [isOnly, setOnly] = useState(filters.isOnly);
    const [hasError, setHasError] = useState(false);

    const handleSubmit = event => {
        event.preventDefault();
        setHasError(!isValid(days));
        if (isValid(days)) {
            onApply({days: Number(days), isOnly});
        }
    };

    return (
        <form noValidate className={styles.toolbar} onSubmit={handleSubmit}>
            <div className={styles.field}>
                <label htmlFor={DAYS_ID}>{daysLabel}</label>
                {hasError && <span id={`${DAYS_ID}-error`} className={styles.fieldError} role="alert">{t('accessReview.daysError', {max: MAX_DAYS})}</span>}
                <input
                    type="text"
                    inputMode="numeric"
                    id={DAYS_ID}
                    className={styles.input}
                    autoComplete="off"
                    aria-invalid={hasError}
                    aria-describedby={hasError ? `${DAYS_ID}-error` : undefined}
                    value={days}
                    onChange={event => setDays(event.target.value.trim())}
                />
            </div>
            <label className={styles.checkbox}>
                <input type="checkbox" checked={isOnly} onChange={event => setOnly(event.target.checked)}/>
                {onlyLabel}
            </label>
            <button type="submit" className={styles.primaryButton}>{t('accessReview.apply')}</button>
        </form>
    );
};

LimitForm.propTypes = {
    daysLabel: PropTypes.string.isRequired,
    onlyLabel: PropTypes.string.isRequired,
    filters: PropTypes.shape({days: PropTypes.number, isOnly: PropTypes.bool}).isRequired,
    onApply: PropTypes.func.isRequired
};

export default LimitForm;
