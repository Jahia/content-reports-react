import React, {useState} from 'react';
import PropTypes from 'prop-types';
import {useTranslation} from 'react-i18next';
import {ACCESS_REVIEW_TOKENS_QUERY} from '../../../graphql/accessReviewQueries';
import LimitForm from './LimitForm';
import ReviewResult from './ReviewResult';
import {useReviewView} from './useReviewView';
import {formatDate} from './formats';
import styles from './AccessReview.module.scss';

const TokenView = ({executeQuery, maxAgeDays}) => {
    const {t, i18n} = useTranslation('contentReportReact');
    const [filters, setFilters] = useState({days: maxAgeDays, isOnly: false});
    const view = useReviewView({
        executeQuery,
        query: ACCESS_REVIEW_TOKENS_QUERY,
        fileName: 'api-tokens',
        filters: {days: filters.days, onlyToReview: filters.isOnly}
    });

    // The server gives no view when the module of the tokens was never installed
    if (view.isLoaded && !view.page) {
        return <p className={styles.info} role="status">{t('accessReview.tokens.noModule')}</p>;
    }

    return (
        <>
            <LimitForm daysLabel={t('accessReview.tokens.days')} onlyLabel={t('accessReview.tokens.only')} filters={filters} onApply={setFilters}/>
            <ReviewResult
                view={view}
                caption={t('accessReview.tokens.caption')}
                emptyText={t('accessReview.tokens.empty')}
                columns={[
                    {key: 'ownerPath', label: t('accessReview.columns.owner'), render: row => row.ownerPath},
                    {key: 'name', label: t('accessReview.columns.name'), render: row => row.name},
                    {key: 'state', label: t('accessReview.columns.state'), render: row => t(`accessReview.states.${row.state}`)},
                    {key: 'issues', label: t('accessReview.columns.issues'), render: row => row.issues.map(issue => t(`accessReview.issues.${issue}`)).join(', ') || '–'},
                    {key: 'created', label: t('accessReview.columns.created'), render: row => formatDate(row.created, i18n.language)},
                    {key: 'expiration', label: t('accessReview.columns.expiration'), render: row => row.expiration ? formatDate(row.expiration, i18n.language) : t('accessReview.never')},
                    {key: 'scopes', label: t('accessReview.columns.scopes'), render: row => row.scopes.join(', ') || '–'}
                ]}
            />
        </>
    );
};

TokenView.propTypes = {
    executeQuery: PropTypes.func.isRequired,
    maxAgeDays: PropTypes.number.isRequired
};

export default TokenView;
