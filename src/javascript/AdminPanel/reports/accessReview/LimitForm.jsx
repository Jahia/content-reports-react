import React, {useState} from 'react';
import PropTypes from 'prop-types';
import {useTranslation} from 'react-i18next';
import TextField from './TextField';
import styles from './AccessReview.module.scss';

const MAX_DAYS = 36500;

const isValid = days => /^\d+$/.test(days) && Number(days) >= 1 && Number(days) <= MAX_DAYS;

/** A number of days, and a box that keeps only the lines to review. */
const LimitForm = ({daysLabel, onlyLabel, filters, onApply}) => {
    const {t} = useTranslation('contentReportReact');
    const [days, setDays] = useState(String(filters.days));
    const [isOnly, setOnly] = useState(filters.isOnly);
    const [hasError, setHasError] = useState(false);
    const [attempt, setAttempt] = useState(0);

    const handleSubmit = event => {
        event.preventDefault();
        setHasError(!isValid(days));
        setAttempt(attempt + 1);
        if (isValid(days)) {
            onApply({days: Number(days), isOnly});
        }
    };

    return (
        <form noValidate className={styles.toolbar} onSubmit={handleSubmit}>
            <TextField
                id="content-reports-access-review-days"
                label={daysLabel}
                hint={t('accessReview.daysHint', {max: MAX_DAYS})}
                error={hasError ? t('accessReview.daysError', {max: MAX_DAYS}) : undefined}
                attempt={attempt}
                inputMode="numeric"
                value={days}
                onChange={text => setDays(text.trim())}
            />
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
