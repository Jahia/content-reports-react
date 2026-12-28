import React from 'react';
import PropTypes from 'prop-types';
import styles from './AccessReview.module.scss';

/** A field that must have a value, with its label, its help and its error. A new attempt announces the same error again. */
const TextField = ({id, label, hint, error, attempt, value, onChange, inputMode}) => (
    <div className={styles.field}>
        <label htmlFor={id}>{label}</label>
        <span id={`${id}-hint`} className={styles.hint}>{hint}</span>
        {error && <span key={attempt} id={`${id}-error`} className={styles.fieldError} role="alert">{error}</span>}
        <input
            type="text"
            inputMode={inputMode}
            id={id}
            className={styles.input}
            autoComplete="off"
            aria-required="true"
            aria-invalid={Boolean(error)}
            aria-describedby={error ? `${id}-hint ${id}-error` : `${id}-hint`}
            value={value}
            onChange={event => onChange(event.target.value)}
        />
    </div>
);

TextField.propTypes = {
    id: PropTypes.string.isRequired,
    label: PropTypes.string.isRequired,
    hint: PropTypes.string.isRequired,
    error: PropTypes.string,
    attempt: PropTypes.number.isRequired,
    value: PropTypes.string.isRequired,
    onChange: PropTypes.func.isRequired,
    inputMode: PropTypes.string
};

export default TextField;
